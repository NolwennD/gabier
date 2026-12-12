package eu.gabier.daemon;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class ShownErrorsTest {

    private final ShownErrors errors = new ShownErrors();
    private final CompletableFuture<String> answer = new CompletableFuture<>();

    @Test
    void givesTheLastErrorShownWhileTheRequestWaitsForItsAnswer() {
        var answered = errors.during(() -> answer);
        errors.show("first");
        errors.show("why it is declined");
        answer.complete("no edit");

        assertThat(answered.join().answer()).isEqualTo("no edit");
        assertThat(answered.join().error()).contains("why it is declined");
    }

    @Test
    void leavesOutAnErrorShownBeforeTheRequest() {
        errors.show("of an earlier request");
        var answered = errors.during(() -> answer);
        answer.complete("no edit");

        assertThat(answered.join().error()).isEmpty();
    }

    @Test
    void leavesOutAnErrorShownOnceTheRequestIsAnswered() {
        var answered = errors.during(() -> answer);
        answer.complete("no edit");
        errors.show("of something else");

        assertThat(answered.join().error()).isEmpty();
    }

    @Test
    void takesAnErrorThatTheSendingOfTheRequestShows() {
        var answered = errors.during(() -> {
            errors.show("at once");
            return answer;
        });
        answer.complete("no edit");

        assertThat(answered.join().error()).contains("at once");
    }
}
