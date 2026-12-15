package co.vimagox.huella;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** An observer the core finds on the class path, for a script that expects a window released. */
public final class FoundObserver implements Observer {

    static volatile int made;

    public FoundObserver() {
        made++;
    }

    @Override
    public Set<String> states() {
        return Collections.singleton("released");
    }

    @Override
    public CompletableFuture<Answer> expect(Target target, String state) {
        return CompletableFuture.completedFuture(Answer.notChecked(target + " was not followed: found on the class path"));
    }
}
