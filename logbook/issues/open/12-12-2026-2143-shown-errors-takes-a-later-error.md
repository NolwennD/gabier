# A late error of jdtls is not taken for the reason of a refusal

Opened: 12-12-2026 21:43
On hold: found by the review of `signature-and-move-review-suggestions`; the window is between the sending of a request and the next statement, and no use has met it. Lifted when a refusal gives a reason that is not its own.

`ShownErrors` (the daemon) watches the answer only once the request is returned: an answer that is already there is seen late, and an error jdtls shows after it can be taken as the reason of the refusal, which its comment and Javadoc say cannot be.

Done when:
- an error shown after the answer of the awaited request is never relayed, also when the answer is there before it is watched, shown by a test; or the comment and the Javadoc say what is not covered;
- `bin/ci` passes.
