/*
 * MIT License
 *
 * Copyright (c) 2021 TerraForged
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.terraforged.engine.concurrent.batch;

import com.terraforged.engine.concurrent.Resource;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

public class TaskBatcher implements Batcher, BatchTask.Notifier, Resource<Batcher> {

    private final Executor executor;

    private volatile CountDownLatch latch;

    public TaskBatcher(Executor executor) {
        this.executor = executor;
    }

    @Override
    public Batcher get() {
        return this;
    }

    @Override
    public boolean isOpen() {
        CountDownLatch latch = this.latch;
        return latch != null && latch.getCount() > 0;
    }

    @Override
    public void markDone() {
        CountDownLatch latch = this.latch;
        latch.countDown();
    }

    @Override
    public void size(int size) {
        this.latch = new CountDownLatch(size);
    }

    @Override
    public void submit(Runnable task) {

    }

    @Override
    public void submit(BatchTask task) {
        CountDownLatch latch = this.latch;
        if (latch == null) {
            throw new IllegalStateException("Submitted batch task before setting the size limit!");
        }

        task.setNotifier(this);
        executor.execute(task);
    }

    @Override
    public void close() {
        CountDownLatch latch = this.latch;
        if (latch == null) {
            throw new IllegalStateException("Closed batcher before any work was done!");
        }

        try {
            if (!latch.await(60, TimeUnit.SECONDS)) {
                throw new BatchTimeoutException("Heightmap generation took over 60 seconds. Check logs for errors");
            }
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }
}
