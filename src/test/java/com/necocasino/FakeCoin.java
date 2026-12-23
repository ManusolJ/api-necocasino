package com.necocasino;

import org.springframework.context.annotation.Primary;

import java.util.random.RandomGenerator;

/** The draws of every game, landing where each test tells them to. */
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
        throw new UnsupportedOperationException("Only coins are faked");
    }
}
