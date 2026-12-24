package com.necocasino;

import org.springframework.context.annotation.Primary;

import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

/** The draws of every game: coins land where each test tells them to, and the rest is left to chance. */
@Primary
public class FakeCoin implements RandomGenerator {

    private volatile boolean heads = true;

    public void landOnHeads() {
        heads = true;
    }

    public void landOnTails() {
        heads = false;
    }

    @Override
    public boolean nextBoolean() {
        return heads;
    }

    @Override
    public long nextLong() {
        return ThreadLocalRandom.current().nextLong();
    }
}
