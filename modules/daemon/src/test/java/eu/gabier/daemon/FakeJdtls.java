package eu.gabier.daemon;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.Pipe;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.function.Function;
import org.eclipse.lsp4j.CodeAction;
import org.eclipse.lsp4j.CodeActionParams;
import org.eclipse.lsp4j.Command;
import org.eclipse.lsp4j.CompletionItem;
import org.eclipse.lsp4j.CompletionList;
import org.eclipse.lsp4j.CompletionParams;
import org.eclipse.lsp4j.DefinitionParams;
import org.eclipse.lsp4j.Diagnostic;
import org.eclipse.lsp4j.DidChangeConfigurationParams;
import org.eclipse.lsp4j.DidChangeTextDocumentParams;
import org.eclipse.lsp4j.DidChangeWatchedFilesParams;
import org.eclipse.lsp4j.DidCloseTextDocumentParams;
import org.eclipse.lsp4j.DidOpenTextDocumentParams;
import org.eclipse.lsp4j.DidSaveTextDocumentParams;
import org.eclipse.lsp4j.DocumentSymbol;
import org.eclipse.lsp4j.DocumentSymbolParams;
import org.eclipse.lsp4j.ExecuteCommandParams;
import org.eclipse.lsp4j.FileChangeType;
import org.eclipse.lsp4j.InitializeParams;
import org.eclipse.lsp4j.InitializeResult;
import org.eclipse.lsp4j.InitializedParams;
import org.eclipse.lsp4j.Location;
import org.eclipse.lsp4j.LocationLink;
import org.eclipse.lsp4j.MessageParams;
import org.eclipse.lsp4j.MessageType;
import org.eclipse.lsp4j.PrepareRenameDefaultBehavior;
import org.eclipse.lsp4j.PrepareRenameParams;
import org.eclipse.lsp4j.PrepareRenameResult;
import org.eclipse.lsp4j.PublishDiagnosticsParams;
import org.eclipse.lsp4j.ReferenceParams;
import org.eclipse.lsp4j.Registration;
import org.eclipse.lsp4j.RegistrationParams;
import org.eclipse.lsp4j.RenameParams;
import org.eclipse.lsp4j.ServerCapabilities;
import org.eclipse.lsp4j.SymbolInformation;
import org.eclipse.lsp4j.TextDocumentIdentifier;
import org.eclipse.lsp4j.WorkspaceEdit;
import org.eclipse.lsp4j.jsonrpc.Launcher;
import org.eclipse.lsp4j.jsonrpc.ResponseErrorException;
import org.eclipse.lsp4j.jsonrpc.messages.Either;
import org.eclipse.lsp4j.jsonrpc.messages.Either3;
import org.eclipse.lsp4j.jsonrpc.messages.ResponseErrorCode;
import org.eclipse.lsp4j.jsonrpc.services.JsonNotification;
import org.eclipse.lsp4j.jsonrpc.services.JsonRequest;
import org.eclipse.lsp4j.launch.LSPLauncher;
import org.eclipse.lsp4j.services.LanguageClient;
import org.eclipse.lsp4j.services.TextDocumentService;
import org.eclipse.lsp4j.services.WorkspaceService;
import org.jspecify.annotations.Nullable;

/**
 * A language server standing in for jdtls, in this process: it speaks LSP4J over pipes to the adapter, and a child
 * process ({@code sleep}, {@code sh -c "exit 3"}) stands in for the jdtls process, so that its exit, its tree and its
 * death can be seen. The test scripts it before {@code start}: what it answers, and when it stays silent.
 */
final class FakeJdtls implements JdtlsStarter, AutoCloseable {

    /** The client as the server sees it: the LSP one, and the {@code language/status} extension of jdtls. */
    interface StatusClient extends LanguageClient {

        @JsonNotification("language/status")
        void status(JdtlsClient.Status status);

        @JsonRequest("workspace/executeClientCommand")
        CompletableFuture<Object> executeClientCommand(ExecuteCommandParams command);
    }

    /** What the server does with {@code shutdown}. */
    enum Shutdown {
        ANSWERS,
        FAILS,
        NEVER_ANSWERS,
        /** Answers {@code shutdown}, then does not leave when told to exit. */
        STAYS_ALIVE
    }

    private static final String METHOD = "workspace/didChangeWatchedFiles";
    private static final List<List<String>> DEFAULT_WATCHERS = List.of(List.of("**/*.java"));

    /** The command of the child process that stands in for the jdtls process. */
    private String[] child = {"sleep", "300"};

    private int children;
    private volatile List<ProcessHandle> launched = List.of();
    private CompletableFuture<ProcessHandle> onExitOfHandle;
    private boolean answersInitialize = true;
    private String status = "ServiceReady";
    private Shutdown shutdown = Shutdown.ANSWERS;
    private Runnable onInitialize = () -> {};
    private Runnable onShutdown = () -> {};
    private final List<List<String>> projectAnswers = new ArrayList<>();
    private final AtomicInteger projectRequests = new AtomicInteger();

    private final CompletableFuture<InitializeParams> initializeParams = new CompletableFuture<>();
    private final AtomicInteger initializedNotifications = new AtomicInteger();
    private final AtomicInteger shutdownRequests = new AtomicInteger();
    private final AtomicInteger exitNotifications = new AtomicInteger();
    private final CountDownLatch exited = new CountDownLatch(1);
    private final List<String> commands = new CopyOnWriteArrayList<>();
    private boolean answersNothingToProjects;
    private volatile boolean acknowledgesChanges = true;
    private volatile Duration acknowledgmentDelay = Duration.ZERO;
    private final List<String> received = new CopyOnWriteArrayList<>();
    private String publishesOnInitialized = "";
    private final Map<String, List<List<Diagnostic>>> publicationsOnOpen = new ConcurrentHashMap<>();
    private Duration pauseBetweenPublications = Duration.ZERO;
    private final List<Opened> opened = new CopyOnWriteArrayList<>();
    private final List<String> closed = new CopyOnWriteArrayList<>();
    private final List<String> documentEvents = new CopyOnWriteArrayList<>();
    private CompletableFuture<Either3<org.eclipse.lsp4j.Range, PrepareRenameResult, PrepareRenameDefaultBehavior>>
            prepareRenameAnswer = new CompletableFuture<>();
    private CompletableFuture<WorkspaceEdit> renameAnswer = new CompletableFuture<>();
    private final Map<Boolean, CompletableFuture<List<? extends Location>>> referencesAnswers =
            new ConcurrentHashMap<>();
    private final List<ReferenceParams> referenced = new CopyOnWriteArrayList<>();
    private final List<PrepareRenameParams> prepared = new CopyOnWriteArrayList<>();
    private final List<RenameParams> renamed = new CopyOnWriteArrayList<>();
    private CompletableFuture<List<Either<SymbolInformation, DocumentSymbol>>> documentSymbolAnswer =
            new CompletableFuture<>();
    private CompletableFuture<Either<List<? extends Location>, List<? extends LocationLink>>> definitionAnswer =
            new CompletableFuture<>();
    private final List<DefinitionParams> definitionRequests = new CopyOnWriteArrayList<>();
    private CompletableFuture<List<Either<Command, CodeAction>>> codeActionAnswer = new CompletableFuture<>();
    private CompletableFuture<CodeAction> resolveAnswer = new CompletableFuture<>();
    private final List<CodeActionParams> codeActionRequests = new CopyOnWriteArrayList<>();
    private final List<CodeAction> resolveRequests = new CopyOnWriteArrayList<>();
    private CompletableFuture<JdtlsServer.RefactorEdit> refactorEditAnswer = new CompletableFuture<>();
    private final List<JdtlsServer.RefactorEditParams> refactorEditRequests = new CopyOnWriteArrayList<>();
    private CompletableFuture<JdtlsServer.SignatureInfo> signatureInfoAnswer = new CompletableFuture<>();
    private final List<CodeActionParams> signatureInfoRequests = new CopyOnWriteArrayList<>();
    private CompletableFuture<JdtlsServer.MoveDestinations> destinationsAnswer = new CompletableFuture<>();
    private final List<JdtlsServer.MoveParams> destinationsRequests = new CopyOnWriteArrayList<>();
    private final List<MessageParams> shownOnSignatureInfo = new CopyOnWriteArrayList<>();
    private final List<MessageParams> shownOnRefactorEdit = new CopyOnWriteArrayList<>();
    private CompletableFuture<WorkspaceEdit> cleanupAnswer = new CompletableFuture<>();
    private final List<TextDocumentIdentifier> cleanupRequests = new CopyOnWriteArrayList<>();
    private final List<Object> configurations = new CopyOnWriteArrayList<>();
    /** The JDK the projects are bound to, for a fake that binds as jdtls does ({@link #bindsAsJdtlsDoes}). */
    private volatile @Nullable Path boundJdk;

    private volatile boolean readsInitializationOptions = true;
    private CompletableFuture<JdtlsServer.RefactorEdit> moveAnswer = new CompletableFuture<>();
    private final List<JdtlsServer.MoveParams> moveRequests = new CopyOnWriteArrayList<>();
    private volatile Consumer<JdtlsServer.MoveParams> onMove = params -> {};
    private CompletableFuture<Either<List<CompletionItem>, CompletionList>> completionAnswer =
            new CompletableFuture<>();
    private final List<CompletionParams> completionRequests = new CopyOnWriteArrayList<>();
    private CompletableFuture<Object> buildAnswer = CompletableFuture.completedFuture(null);
    private final List<Boolean> buildRequests = new CopyOnWriteArrayList<>();
    private volatile Runnable onBuild = () -> {};
    private final Map<String, Function<String, Object>> projectCommandAnswers = new ConcurrentHashMap<>();
    private final List<String> projectCommands = new CopyOnWriteArrayList<>();
    private volatile @Nullable RuntimeException settingsFail;
    private CompletableFuture<Object> sourcePathsAnswer = new CompletableFuture<>();
    private final AtomicInteger sourcePathRequests = new AtomicInteger();
    private final List<List<String>> registeredWatchers = new ArrayList<>();
    private volatile boolean watchersHeldBack;
    private final List<DidChangeWatchedFilesParams> watched = new CopyOnWriteArrayList<>();

    private volatile Process process;
    private volatile Path data;
    private volatile Future<Void> serving;
    private final List<AutoCloseable> channels = new ArrayList<>();
    private volatile StatusClient client;
    private volatile List<String> startingStatuses = List.of();
    private volatile @Nullable JsonElement chooseImportsSelections;
    private final List<Object> commandAnswers = new CopyOnWriteArrayList<>();

    /** The child that stands in for the jdtls process; the default one sleeps until it is killed. */
    FakeJdtls child(String... command) {
        this.child = command;
        return this;
    }

    /**
     * The command of the child process starts this many processes in turn ({@code sh -c "sleep 300 & wait"} starts
     * one): {@code start} returns only once they run, so that no test reads the tree before it exists.
     */
    FakeJdtls whoseLauncherStarts(int children) {
        this.children = children;
        return this;
    }

    /** The process survives the kill signal as far as its handle tells: {@code onExit()} answers this future. */
    FakeJdtls whoseHandleExitsAs(CompletableFuture<ProcessHandle> onExit) {
        this.onExitOfHandle = onExit;
        return this;
    }

    FakeJdtls neverAnswersInitialize() {
        this.answersInitialize = false;
        return this;
    }

    /**
     * The {@code Starting} statuses jdtls sends while it starts, in order, before the final one (what jdtls really
     * does: observed on the real jdtls, see {@code StartProgressReplayTest}).
     */
    FakeJdtls reportsWhileStarting(String... messages) {
        this.startingStatuses = List.of(messages);
        return this;
    }

    /** The {@code language/status} sent after {@code initialized}: {@code ServiceReady} by default, or none. */
    FakeJdtls sendsStatus(String type) {
        this.status = type;
        if (!type.isBlank() && !"ServiceReady".equals(type)) {
            FakeOnlyGuard.failureScripted("the status is " + type);
        }
        return this;
    }

    FakeJdtls shutdown(Shutdown shutdown) {
        this.shutdown = shutdown;
        if (shutdown != Shutdown.ANSWERS) {
            FakeOnlyGuard.failureScripted("shutdown " + shutdown);
        }
        return this;
    }

    FakeJdtls onInitialize(Runnable action) {
        this.onInitialize = action;
        return this;
    }

    FakeJdtls onShutdown(Runnable action) {
        this.onShutdown = action;
        return this;
    }

    /** {@code java.project.getAll} answers {@code null}, which is not a list of projects. */
    FakeJdtls answersNothingToProjects() {
        this.answersNothingToProjects = true;
        FakeOnlyGuard.failureScripted("the projects are null");
        return this;
    }

    /** Publishes an empty list of diagnostics for the URI, right after {@code initialized} and before any status. */
    FakeJdtls publishesDiagnosticsFor(String uri) {
        this.publishesOnInitialized = uri;
        return this;
    }

    /** What jdtls was sent with a {@code didOpen}. */
    record Opened(String uri, String text) {}

    /**
     * Publishes these diagnostics for the file when it is opened, in the stages given (one publication per list), as
     * jdtls does for a file it opens: a quick one, then the one after the build.
     */
    @SafeVarargs
    final FakeJdtls publishesOnOpen(Path file, List<Diagnostic>... stages) {
        publicationsOnOpen.put(file.toUri().toString(), List.of(stages));
        return this;
    }

    /** The time the fake lets pass between two stages of the publication of a file. */
    FakeJdtls pausesBetweenPublications(Duration pause) {
        this.pauseBetweenPublications = pause;
        return this;
    }

    /**
     * The answer to {@code textDocument/prepareRename}, whatever the position: a range, null (nothing can be renamed)
     * or a failed future (a refusal). Unscripted, the request never gets an answer.
     */
    FakeJdtls prepareRenameAnswers(
            CompletableFuture<Either3<org.eclipse.lsp4j.Range, PrepareRenameResult, PrepareRenameDefaultBehavior>>
                    answer) {
        this.prepareRenameAnswer = scripted("prepareRename", answer);
        return this;
    }

    /**
     * The answer to {@code textDocument/rename}, whatever the request: an edit, null or a failed future (a refusal).
     * Unscripted, the request never gets an answer.
     */
    FakeJdtls renameAnswers(CompletableFuture<WorkspaceEdit> answer) {
        this.renameAnswer = scripted("rename", answer);
        return this;
    }

    /**
     * The answer to {@code textDocument/references} when the request includes the declaration or not: the locations,
     * null or a failed future. Unscripted, the request never gets an answer.
     */
    FakeJdtls referencesAnswers(boolean includeDeclaration, CompletableFuture<List<? extends Location>> answer) {
        this.referencesAnswers.put(includeDeclaration, scripted("references", answer));
        return this;
    }

    /**
     * The answer to {@code textDocument/documentSymbol}, whatever the request: the symbols, null or a failed future.
     * Unscripted, the request never gets an answer.
     */
    FakeJdtls documentSymbolAnswers(CompletableFuture<List<Either<SymbolInformation, DocumentSymbol>>> answer) {
        this.documentSymbolAnswer = scripted("documentSymbol", answer);
        return this;
    }

    /**
     * The answer to {@code textDocument/definition}, whatever the request: the locations or links, null or a failed
     * future. Unscripted, the request never gets an answer.
     */
    FakeJdtls definitionAnswers(
            CompletableFuture<Either<List<? extends Location>, List<? extends LocationLink>>> answer) {
        this.definitionAnswer = scripted("definition", answer);
        return this;
    }

    /** The {@code textDocument/definition} requests received, in order. */
    List<DefinitionParams> definitionRequests() {
        return List.copyOf(definitionRequests);
    }

    /**
     * The answer to {@code textDocument/codeAction}, whatever the request: the actions, null or a failed future.
     * Unscripted, the request never gets an answer.
     */
    FakeJdtls codeActionAnswers(CompletableFuture<List<Either<Command, CodeAction>>> answer) {
        this.codeActionAnswer = scripted("codeAction", answer);
        return this;
    }

    /**
     * The answer to {@code codeAction/resolve}, whatever the action: the action with its edit, null or a failed
     * future. Unscripted, the request never gets an answer.
     */
    FakeJdtls resolveAnswers(CompletableFuture<CodeAction> answer) {
        this.resolveAnswer = scripted("codeAction/resolve", answer);
        return this;
    }

    /**
     * The answer to {@code java/getRefactorEdit}, whatever the request: the edit and the rename to run after it, null or
     * a failed future (a refusal). Unscripted, the request never gets an answer.
     */
    FakeJdtls refactorEditAnswers(CompletableFuture<JdtlsServer.RefactorEdit> answer) {
        this.refactorEditAnswer = scripted("getRefactorEdit", answer);
        return this;
    }

    /**
     * The answer to {@code java/getChangeSignatureInfo}, whatever the request: the signature, null or a failed future.
     * Unscripted, the request never gets an answer.
     */
    FakeJdtls signatureInfoAnswers(CompletableFuture<JdtlsServer.SignatureInfo> answer) {
        this.signatureInfoAnswer = scripted("getChangeSignatureInfo", answer);
        return this;
    }

    /** The {@code java/getChangeSignatureInfo} requests received, in order. */
    List<CodeActionParams> signatureInfoRequests() {
        return signatureInfoRequests;
    }

    /** A message jdtls shows the user ({@code window/showMessage}) while it answers the signature of a method. */
    FakeJdtls showsOnSignatureInfo(MessageType type, String message) {
        shownOnSignatureInfo.add(new MessageParams(type, message));
        return this;
    }

    /** A message jdtls shows the user while it answers {@code java/getRefactorEdit}. */
    FakeJdtls showsOnRefactorEdit(MessageType type, String message) {
        shownOnRefactorEdit.add(new MessageParams(type, message));
        return this;
    }

    /**
     * The answer to {@code java/cleanup}, whatever the request: the edit, null or a failed future (a refusal). Unscripted,
     * the request never gets an answer.
     */
    FakeJdtls cleanupAnswers(CompletableFuture<WorkspaceEdit> answer) {
        this.cleanupAnswer = scripted("cleanup", answer);
        return this;
    }

    /** The {@code java/cleanup} requests received, in order. */
    List<TextDocumentIdentifier> cleanupRequests() {
        return cleanupRequests;
    }

    /** The settings of the {@code workspace/didChangeConfiguration} notifications received, in order. */
    List<Object> configurations() {
        return configurations;
    }

    /**
     * The answer to {@code java/move}, whatever the request: the edit, null or a failed future (a refusal). Unscripted,
     * the request never gets an answer.
     */
    FakeJdtls moveAnswers(CompletableFuture<JdtlsServer.RefactorEdit> answer) {
        this.moveAnswer = scripted("move", answer);
        return this;
    }

    /**
     * The answer to {@code java/getMoveDestinations}, whatever the request: the destinations, null or a failed future.
     * Unscripted, the request never gets an answer.
     */
    FakeJdtls destinationsAnswers(CompletableFuture<JdtlsServer.MoveDestinations> answer) {
        this.destinationsAnswer = scripted("getMoveDestinations", answer);
        return this;
    }

    /** The {@code java/getMoveDestinations} requests received, in order. */
    List<JdtlsServer.MoveParams> destinationsRequests() {
        return destinationsRequests;
    }

    /**
     * The answer to {@code textDocument/completion}, whatever the request: the items or a list, null or a failed
     * future. Unscripted, the request never gets an answer.
     */
    FakeJdtls completionAnswers(CompletableFuture<Either<List<CompletionItem>, CompletionList>> answer) {
        this.completionAnswer = scripted("completion", answer);
        return this;
    }

    /** The {@code textDocument/completion} requests received, in order. */
    List<CompletionParams> completionRequests() {
        return completionRequests;
    }

    /**
     * The answer to {@code java/buildWorkspace}, whatever the request: the answer jdtls gives once the build is over
     * (null for the incremental one, which is the default), or a future a test completes when the build ends, or a
     * failed one.
     */
    FakeJdtls buildAnswers(CompletableFuture<Object> answer) {
        this.buildAnswer = scripted("buildWorkspace", answer);
        return this;
    }

    /** What happens when a {@code java/buildWorkspace} request arrives, before it is answered: the build publishes. */
    FakeJdtls onBuild(Runnable action) {
        this.onBuild = action;
        return this;
    }

    /** The {@code java/buildWorkspace} requests received, in order, each with whether it forces a rebuild. */
    List<Boolean> buildRequests() {
        return buildRequests;
    }

    /**
     * Publishes the diagnostics of a file now, as jdtls does for a file nobody opened, once a build has run. The server
     * must be started: the publication goes to the client.
     */
    FakeJdtls publishes(Path file, List<Diagnostic> diagnostics) {
        client.publishDiagnostics(new PublishDiagnosticsParams(file.toUri().toString(), diagnostics));
        return this;
    }

    /**
     * The answer to {@code java.project.listSourcePaths}: what jdtls gives, a result whose {@code data} lists the
     * source folders ({@code path}), then anything a test wants to script (null, another shape, a failed future).
     * Unscripted, the command never gets an answer.
     */
    FakeJdtls sourcePathsAnswers(CompletableFuture<Object> answer) {
        this.sourcePathsAnswer = scripted("listSourcePaths", answer);
        return this;
    }

    /** The source folders of the project, in the shape jdtls lists them. */
    FakeJdtls listsSourcePaths(Path... folders) {
        var data = Arrays.stream(folders)
                .map(folder -> Map.of("path", folder.toString(), "projectName", "project"))
                .toList();
        return sourcePathsAnswers(CompletableFuture.completedFuture(Map.of("status", true, "data", data)));
    }

    /**
     * The answer to a command of jdtls that is asked for one project ({@code java.project.getSettings}, {@code
     * java.project.getClasspaths}): the URI of the project, its first argument, tells which. The answer is serialized
     * as jdtls does, so the adapter reads the generic JSON values it reads from the real one.
     */
    FakeJdtls answersForEachProject(String command, Function<String, Object> answer) {
        this.projectCommandAnswers.put(command, answer);
        return this;
    }

    /** Fails the settings of a project that are not scripted (the JDK jdtls bound it to, asked when it is ready). */
    FakeJdtls failsToTellTheJdk() {
        this.settingsFail = new IllegalStateException("no settings");
        return this;
    }

    /** The JDK every project is bound to, as {@code java.project.getSettings} tells it ({@link JdtlsRuntimes}). */
    FakeJdtls boundToJdk(Path home) {
        return answersForEachProject(
                "java.project.getSettings", uri -> Map.of(JdtlsRuntimes.VM_LOCATION, home.toString()));
    }

    /**
     * Binds the projects as the real jdtls does, which {@code JdtlsRuntimesReplayTest} replays: to the JDK it draws
     * ({@code drawn}) until a client declares one in {@code java.configuration.runtimes}, in its initialization options
     * (a new workspace is bound to it at once) or with {@code workspace/didChangeConfiguration} (the binding changes at
     * once), and an entry whose folder does not exist is ignored. The fake has one environment: the first entry that
     * can be used binds every project.
     */
    FakeJdtls bindsAsJdtlsDoes(Path drawn) {
        this.boundJdk = drawn;
        return answersForEachProject(
                "java.project.getSettings", uri -> Map.of(JdtlsRuntimes.VM_LOCATION, String.valueOf(boundJdk)));
    }

    /**
     * A jdtls on a kept workspace builds before it reads what the client says in its initialization (measured, see
     * {@code docs/daemon.md}), so the JDKs it declares there bind nothing: only {@code didChangeConfiguration} does.
     */
    FakeJdtls ignoringTheInitialization() {
        this.readsInitializationOptions = false;
        return this;
    }

    private void declares(JsonObject java) {
        if (!java.has("configuration")) {
            return;
        }
        for (JsonElement runtime : java.getAsJsonObject("configuration").getAsJsonArray("runtimes")) {
            Path declared = Path.of(runtime.getAsJsonObject().get("path").getAsString());
            if (declared.toFile().exists()) {
                boundJdk = declared;
                return;
            }
        }
    }

    /** The commands of a project received, each with its arguments as JSON, in the order they came. */
    List<String> projectCommandsReceived() {
        return projectCommands;
    }

    /** The number of {@code java.project.listSourcePaths} commands received. */
    int sourcePathRequests() {
        return sourcePathRequests.get();
    }

    /** What happens when a {@code java/move} request arrives, before it is answered: a test looks at the disk then. */
    FakeJdtls onMove(Consumer<JdtlsServer.MoveParams> action) {
        this.onMove = action;
        return this;
    }

    /** The {@code java/move} requests received, in order. */
    List<JdtlsServer.MoveParams> moveRequests() {
        return moveRequests;
    }

    /** The {@code java/getRefactorEdit} requests received, in order. */
    List<JdtlsServer.RefactorEditParams> refactorEditRequests() {
        return refactorEditRequests;
    }

    /**
     * Makes the server ask the client to choose between candidates, as jdtls does for a type that several packages
     * declare ({@code java.action.organizeImports.chooseImports}), while it answers the next {@code codeAction}.
     *
     * @param selections the JSON the command carries as its second argument: the candidates of each use
     */
    FakeJdtls asksToChooseImports(String selections) {
        this.chooseImportsSelections = JsonParser.parseString(selections);
        return this;
    }

    /** What the client answered to the commands the server sent it, in order. */
    List<Object> commandAnswers() {
        return commandAnswers;
    }

    /** The {@code codeAction} requests received, in order. */
    List<CodeActionParams> codeActionRequests() {
        return codeActionRequests;
    }

    /** The {@code codeAction/resolve} requests received, in order. */
    List<CodeAction> resolveRequests() {
        return resolveRequests;
    }

    /** The {@code prepareRename} requests received, in order. */
    List<PrepareRenameParams> prepared() {
        return prepared;
    }

    /** The {@code rename} requests received, in order. */
    List<RenameParams> renamed() {
        return renamed;
    }

    /** The {@code references} requests received, in order. */
    List<ReferenceParams> referenced() {
        return referenced;
    }

    /**
     * Registers these globs to be watched ({@code client/registerCapability} for {@code workspace/didChangeWatchedFiles},
     * as jdtls does) once it is ready, in a registration of its own for each call: the start does not end before the
     * client has answered it. A fake that is told none registers {@code **}{@code /*.java}, as every real jdtls registers
     * the files it watches, so that a request is not held back for it.
     */
    FakeJdtls registersWatchersFor(String... globs) {
        registeredWatchers.add(List.of(globs));
        return this;
    }

    /**
     * The registrations of {@link #registersWatchersFor} are not sent when jdtls is ready, but when {@link
     * #registersTheHeldBackWatchers} says so: a jdtls that registers what it watches late in its initialization.
     */
    FakeJdtls holdsBackTheWatchers() {
        watchersHeldBack = true;
        return this;
    }

    /** Sends the registrations that {@link #holdsBackTheWatchers} held back. */
    void registersTheHeldBackWatchers() {
        registerWatchers();
    }

    private void registerWatchers() {
        List<List<String>> registrations = registeredWatchers.isEmpty() ? DEFAULT_WATCHERS : registeredWatchers;
        for (int registration = 0; registration < registrations.size(); registration++) {
            var watchers = new JsonArray();
            for (String glob : registrations.get(registration)) {
                var watcher = new JsonObject();
                watcher.addProperty("globPattern", glob);
                watchers.add(watcher);
            }
            var options = new JsonObject();
            options.add("watchers", watchers);
            client.registerCapability(new RegistrationParams(
                            List.of(new Registration("watchers-" + registration, METHOD, options))))
                    .join();
        }
    }

    /** The deletions of {@code workspace/didChangeWatchedFiles} are not acknowledged by a publication of diagnostics. */
    FakeJdtls neverAcknowledgesChanges() {
        this.acknowledgesChanges = false;
        FakeOnlyGuard.failureScripted("the changes are never acknowledged");
        return this;
    }

    /** The acknowledgments are given again from now on (after {@link #neverAcknowledgesChanges}). */
    FakeJdtls acknowledgesChangesFromNow() {
        this.acknowledgesChanges = true;
        return this;
    }

    /**
     * The acknowledgments of the changes come this long after the notification, on a thread of their own: jdtls handles
     * the events on a thread of its own, so a request sent in the meantime is not behind them.
     */
    FakeJdtls delaysAcknowledgments(Duration delay) {
        this.acknowledgmentDelay = delay;
        return this;
    }

    /**
     * What the fake received and sent about files, in the order it happened: {@code didChangeWatchedFiles},
     * {@code acknowledged <file>} (the publication that answers a deletion), {@code didOpen <file>},
     * {@code prepareRename <file>}, {@code rename <file>}, {@code references <file>}, {@code getRefactorEdit <file>} and {@code move <file>}, a file by its name.
     */
    List<String> received() {
        return received;
    }

    private static String named(String uri) {
        return Path.of(java.net.URI.create(uri)).getFileName().toString();
    }

    /** The {@code workspace/didChangeWatchedFiles} notifications received, in order. */
    List<DidChangeWatchedFilesParams> watched() {
        return watched;
    }

    /**
     * The answer, noting for {@link FakeOnlyGuard} when it is a failure that a real jdtls cannot produce on demand: a
     * request that never gets an answer, or a failure other than the response errors {@code InvalidRequest} (a refusal)
     * and {@code InternalError} (a handler of jdtls threw), which jdtls gives and the replay shows.
     */
    private static <T> CompletableFuture<T> scripted(String request, CompletableFuture<T> answer) {
        if (!answer.isDone()) {
            FakeOnlyGuard.failureScripted(request + " is never answered");
        } else if (answer.isCompletedExceptionally() && !isAnErrorJdtlsAnswers(answer.exceptionNow())) {
            FakeOnlyGuard.failureScripted(request + " fails with " + answer.exceptionNow());
        }

        return answer;
    }

    private static boolean isAnErrorJdtlsAnswers(Throwable failure) {
        return failure instanceof ResponseErrorException error
                && List.of(ResponseErrorCode.InvalidRequest.getValue(), ResponseErrorCode.InternalError.getValue())
                        .contains(error.getResponseError().getCode());
    }

    /** What {@code java.project.getAll} answers, in turn; the last answer is repeated. */
    FakeJdtls listsProjects(String... projectUris) {
        projectAnswers.add(List.of(projectUris));
        return this;
    }

    /** Forgets the answers scripted so far: from now on, {@code java.project.getAll} answers these projects. */
    FakeJdtls listsOnlyProjects(String... projectUris) {
        projectAnswers.clear();
        return listsProjects(projectUris);
    }

    @Override
    public JdtlsConnection start(Path dataDirectory) throws IOException {
        this.data = dataDirectory;
        Process started = new ProcessBuilder(child).start();
        awaitChildren(started);
        this.process = onExitOfHandle == null ? started : new StubbornProcess(started, onExitOfHandle);
        Pipe toServer = Pipe.open();
        Pipe fromServer = Pipe.open();
        channels.addAll(List.of(toServer.sink(), toServer.source(), fromServer.sink(), fromServer.source()));
        Launcher<StatusClient> launcher = new LSPLauncher.Builder<StatusClient>()
                .setLocalService(new Server())
                .setRemoteInterface(StatusClient.class)
                .setInput(Channels.newInputStream(toServer.source()))
                .setOutput(Channels.newOutputStream(fromServer.sink()))
                .create();
        this.serving = launcher.startListening();
        this.client = launcher.getRemoteProxy();
        return new JdtlsConnection(
                process, Channels.newInputStream(fromServer.source()), Channels.newOutputStream(toServer.sink()));
    }

    private void awaitChildren(Process started) throws IOException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        List<ProcessHandle> running = executed(started);
        while (running.size() < children) {
            if (System.nanoTime() > deadline) {
                started.destroyForcibly();
                throw new IOException("the launcher did not start " + children + " process(es) in time");
            }
            LockSupport.parkNanos(Duration.ofMillis(5).toNanos());
            running = executed(started);
        }
        launched = running;
    }

    /** The descendants that run their own program: a process just forked still has the arguments of its parent. */
    private static List<ProcessHandle> executed(Process launcher) {
        Optional<String[]> own = launcher.info().arguments();
        return launcher.descendants()
                .filter(child -> child.info().arguments().isPresent()
                        && !Arrays.equals(child.info().arguments().get(), own.orElse(null)))
                .toList();
    }

    /** The processes the launcher had started when {@code start} returned (see {@link #whoseLauncherStarts}). */
    List<ProcessHandle> launched() {
        return launched;
    }

    /** Closes the pipes: from now on, writing to the fake fails as writing to a dead jdtls does. */
    void closePipes() throws Exception {
        for (AutoCloseable channel : channels) {
            channel.close();
        }
    }

    private void pause() {
        try {
            Thread.sleep(pauseBetweenPublications);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    Process process() {
        return process;
    }

    Path data() {
        return data;
    }

    InitializeParams initializeParams() {
        return initializeParams.join();
    }

    int initializedNotifications() {
        return initializedNotifications.get();
    }

    int shutdownRequests() {
        return shutdownRequests.get();
    }

    /** Waits for the {@code exit} notification, which travels on its own thread: true when it came in time. */
    boolean awaitExitNotification() throws InterruptedException {
        return exited.await(10, TimeUnit.SECONDS);
    }

    int exitNotifications() {
        return exitNotifications.get();
    }

    List<Opened> opened() {
        return opened;
    }

    /** The documents closed, once there are as many as expected: the notifications travel on their own thread. */
    List<String> closed(int expected) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (closed.size() < expected && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        return List.copyOf(closed);
    }

    /**
     * The documents opened and closed, in the order it happened ({@code open <file>}, {@code close <file>}), once there
     * are as many closed as expected: what shows whether files were asked together or one after the other.
     */
    List<String> documentEvents(int expectedClosed) throws InterruptedException {
        closed(expectedClosed);

        return List.copyOf(documentEvents);
    }

    List<String> commands() {
        return commands;
    }

    int projectRequests() {
        return projectRequests.get();
    }

    /** Whatever a test left running is ended, so that a red test leaves nothing behind. */
    @Override
    public void close() throws Exception {
        launched.forEach(ProcessHandle::destroyForcibly);
        if (process != null) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
        closePipes();
        if (serving != null) {
            serving.cancel(true);
        }
    }

    private final class Server implements JdtlsServer {

        @Override
        public CompletableFuture<InitializeResult> initialize(InitializeParams params) {
            initializeParams.complete(params);
            if (boundJdk != null && readsInitializationOptions) {
                declares(new Gson()
                        .toJsonTree(params.getInitializationOptions())
                        .getAsJsonObject()
                        .getAsJsonObject("settings")
                        .getAsJsonObject("java"));
            }
            onInitialize.run();
            if (!answersInitialize) {
                return new CompletableFuture<>();
            }
            return CompletableFuture.completedFuture(new InitializeResult(new ServerCapabilities()));
        }

        @Override
        public void initialized(InitializedParams params) {
            initializedNotifications.incrementAndGet();
            if (!publishesOnInitialized.isEmpty()) {
                client.publishDiagnostics(new PublishDiagnosticsParams(publishesOnInitialized, List.of()));
            }
            if (watchersHeldBack) {
                sendStatus();
            } else {
                // The answer to a registration arrives on the thread that is handling this notification.
                Thread.ofVirtual().start(() -> {
                    registerWatchers();
                    sendStatus();
                });
            }
        }

        private void sendStatus() {
            startingStatuses.forEach(message -> client.status(new JdtlsClient.Status("Starting", message)));
            if (!status.isEmpty()) {
                client.status(new JdtlsClient.Status(status, status));
            }
        }

        @Override
        public CompletableFuture<RefactorEdit> getRefactorEdit(RefactorEditParams params) {
            received.add("getRefactorEdit "
                    + named(params.context().getTextDocument().getUri()));
            refactorEditRequests.add(params);
            shownOnRefactorEdit.forEach(client::showMessage);
            return refactorEditAnswer;
        }

        @Override
        public CompletableFuture<SignatureInfo> getChangeSignatureInfo(CodeActionParams params) {
            received.add(
                    "getChangeSignatureInfo " + named(params.getTextDocument().getUri()));
            signatureInfoRequests.add(params);
            shownOnSignatureInfo.forEach(client::showMessage);
            return signatureInfoAnswer;
        }

        @Override
        public CompletableFuture<WorkspaceEdit> cleanup(TextDocumentIdentifier params) {
            received.add("cleanup " + named(params.getUri()));
            cleanupRequests.add(params);
            return cleanupAnswer;
        }

        @Override
        public CompletableFuture<Object> buildWorkspace(boolean forceRebuild) {
            received.add("buildWorkspace");
            buildRequests.add(forceRebuild);
            onBuild.run();
            return buildAnswer;
        }

        @Override
        public CompletableFuture<RefactorEdit> move(MoveParams params) {
            CodeActionParams ofType = params.params();
            received.add("move "
                    + named(
                            ofType != null
                                    ? ofType.getTextDocument().getUri()
                                    : params.sourceUris().getFirst()));
            moveRequests.add(params);
            onMove.accept(params);
            return moveAnswer;
        }

        @Override
        public CompletableFuture<MoveDestinations> getMoveDestinations(MoveParams params) {
            received.add("getMoveDestinations "
                    + named(params.params().getTextDocument().getUri()));
            destinationsRequests.add(params);
            return destinationsAnswer;
        }

        @Override
        public CompletableFuture<Object> shutdown() {
            shutdownRequests.incrementAndGet();
            onShutdown.run();
            return switch (shutdown) {
                case ANSWERS -> CompletableFuture.completedFuture(null);
                case FAILS -> CompletableFuture.failedFuture(new IllegalStateException("shutdown refused"));
                case NEVER_ANSWERS -> new CompletableFuture<>();
                case STAYS_ALIVE -> CompletableFuture.completedFuture(null);
            };
        }

        @Override
        public void exit() {
            exitNotifications.incrementAndGet();
            // Like jdtls, which leaves when it is told to exit.
            if (shutdown != Shutdown.STAYS_ALIVE) {
                process.destroyForcibly();
            }
            exited.countDown();
        }

        @Override
        public TextDocumentService getTextDocumentService() {
            return new TextDocumentService() {
                @Override
                public void didOpen(DidOpenTextDocumentParams params) {
                    String uri = params.getTextDocument().getUri();
                    received.add("didOpen " + named(uri));
                    opened.add(new Opened(uri, params.getTextDocument().getText()));
                    documentEvents.add("open " + named(uri));
                    var stages = publicationsOnOpen.getOrDefault(uri, List.of());
                    for (int stage = 0; stage < stages.size(); stage++) {
                        if (stage > 0) {
                            pause();
                        }
                        client.publishDiagnostics(new PublishDiagnosticsParams(uri, stages.get(stage)));
                    }
                }

                @Override
                public CompletableFuture<
                                Either3<org.eclipse.lsp4j.Range, PrepareRenameResult, PrepareRenameDefaultBehavior>>
                        prepareRename(PrepareRenameParams params) {
                    received.add(
                            "prepareRename " + named(params.getTextDocument().getUri()));
                    prepared.add(params);
                    return prepareRenameAnswer;
                }

                @Override
                public CompletableFuture<WorkspaceEdit> rename(RenameParams params) {
                    received.add("rename " + named(params.getTextDocument().getUri()));
                    renamed.add(params);
                    return renameAnswer;
                }

                @Override
                public CompletableFuture<List<? extends Location>> references(ReferenceParams params) {
                    received.add("references " + named(params.getTextDocument().getUri()));
                    referenced.add(params);
                    return referencesAnswers.getOrDefault(
                            params.getContext().isIncludeDeclaration(), new CompletableFuture<>());
                }

                @Override
                public CompletableFuture<Either<List<? extends Location>, List<? extends LocationLink>>> definition(
                        DefinitionParams params) {
                    received.add("definition " + named(params.getTextDocument().getUri()));
                    definitionRequests.add(params);
                    return definitionAnswer;
                }

                @Override
                public CompletableFuture<List<Either<SymbolInformation, DocumentSymbol>>> documentSymbol(
                        DocumentSymbolParams params) {
                    received.add(
                            "documentSymbol " + named(params.getTextDocument().getUri()));
                    return documentSymbolAnswer;
                }

                @Override
                public CompletableFuture<List<Either<Command, CodeAction>>> codeAction(CodeActionParams params) {
                    received.add("codeAction " + named(params.getTextDocument().getUri()));
                    codeActionRequests.add(params);
                    var selections = chooseImportsSelections;
                    if (selections == null) {
                        return codeActionAnswer;
                    }
                    // Asked and answered on other threads than this one: the answer is read by the thread that is here.
                    return client.executeClientCommand(new ExecuteCommandParams(
                                    "java.action.organizeImports.chooseImports",
                                    List.of(params.getTextDocument().getUri(), selections, false)))
                            .thenCompose(answer -> {
                                commandAnswers.add(answer);
                                return codeActionAnswer;
                            });
                }

                @Override
                public CompletableFuture<Either<List<CompletionItem>, CompletionList>> completion(
                        CompletionParams params) {
                    received.add("completion " + named(params.getTextDocument().getUri()));
                    completionRequests.add(params);
                    return completionAnswer;
                }

                @Override
                public CompletableFuture<CodeAction> resolveCodeAction(CodeAction action) {
                    received.add("resolveCodeAction");
                    resolveRequests.add(action);
                    return resolveAnswer;
                }

                @Override
                public void didChange(DidChangeTextDocumentParams params) {}

                @Override
                public void didClose(DidCloseTextDocumentParams params) {
                    closed.add(params.getTextDocument().getUri());
                    documentEvents.add("close " + named(params.getTextDocument().getUri()));
                }

                @Override
                public void didSave(DidSaveTextDocumentParams params) {}
            };
        }

        @Override
        public WorkspaceService getWorkspaceService() {
            return new WorkspaceService() {
                @Override
                public CompletableFuture<Object> executeCommand(ExecuteCommandParams params) {
                    if (params.getCommand().equals("java.project.listSourcePaths")) {
                        sourcePathRequests.incrementAndGet();
                        return sourcePathsAnswer;
                    }
                    var forTheProject = projectCommandAnswers.get(params.getCommand());
                    if (forTheProject == null && params.getCommand().equals("java.project.getSettings")) {
                        // The JDK of a project, asked when jdtls is ready: not scripted, jdtls says nothing of it.
                        return settingsFail == null
                                ? CompletableFuture.completedFuture(Map.of())
                                : scripted("java.project.getSettings", CompletableFuture.failedFuture(settingsFail));
                    }
                    if (forTheProject != null) {
                        commands.add(params.getCommand());
                        projectCommands.add(params.getCommand() + " " + params.getArguments());
                        String uri = ((JsonElement) params.getArguments().getFirst()).getAsString();
                        return CompletableFuture.completedFuture(forTheProject.apply(uri));
                    }
                    commands.add(params.getCommand());
                    int asked = projectRequests.getAndIncrement();
                    if (answersNothingToProjects) {
                        return CompletableFuture.completedFuture(null);
                    }
                    List<List<String>> answers = projectAnswers;
                    return CompletableFuture.completedFuture(answers.get(Math.min(asked, answers.size() - 1)));
                }

                @Override
                public void didChangeConfiguration(DidChangeConfigurationParams params) {
                    received.add("didChangeConfiguration");
                    configurations.add(params.getSettings());
                    if (boundJdk != null) {
                        declares(new Gson()
                                .toJsonTree(params.getSettings())
                                .getAsJsonObject()
                                .getAsJsonObject("java"));
                    }
                }

                @Override
                public void didChangeWatchedFiles(DidChangeWatchedFilesParams params) {
                    received.add("didChangeWatchedFiles");
                    watched.add(params);
                    // As jdtls does for a deletion, handled after the events before it: that is its acknowledgment.
                    List<String> deleted = params.getChanges().stream()
                            .filter(change -> acknowledgesChanges)
                            .filter(change -> change.getType() == FileChangeType.Deleted)
                            .map(change -> change.getUri())
                            .toList();
                    if (acknowledgmentDelay.isZero()) {
                        acknowledge(deleted);
                    } else {
                        Thread.ofVirtual().start(() -> {
                            LockSupport.parkNanos(acknowledgmentDelay.toNanos());
                            acknowledge(deleted);
                        });
                    }
                }

                private void acknowledge(List<String> uris) {
                    for (String uri : uris) {
                        received.add("acknowledged " + named(uri));
                        client.publishDiagnostics(new PublishDiagnosticsParams(uri, List.of()));
                    }
                }
            };
        }
    }
}
