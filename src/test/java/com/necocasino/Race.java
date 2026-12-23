package com.necocasino;

import com.necocasino.error.ApiException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** The same thing done many times at once. */
public final class Race {

    private Race() {
    }

    /** Runs every attempt, and tells how many weren't refused. */
    public static int run(int attempts, Runnable attempt) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(attempts)) {
            List<Future<Boolean>> running = new ArrayList<>();

            for (int i = 0; i < attempts; i++) {
                running.add(executor.submit(() -> isAccepted(attempt)));
            }

            int accepted = 0;

            for (Future<Boolean> result : running) {
                accepted += result.get() ? 1 : 0;
            }

            return accepted;
        }
    }

    private static boolean isAccepted(Runnable attempt) {
        try {
            attempt.run();

            return true;
        } catch (ApiException ex) {
            return false;
        }
    }
}
