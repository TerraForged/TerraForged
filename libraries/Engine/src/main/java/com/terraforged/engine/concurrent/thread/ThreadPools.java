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

package com.terraforged.engine.concurrent.thread;

import java.lang.ref.WeakReference;

public class ThreadPools {

    public static final ThreadPool NONE = new EmptyThreadPool();

    private static final Object lock = new Object();

    private static WeakReference<ThreadPool> instance = new WeakReference<>(null);

    public static ThreadPool createDefault() {
        return create(defaultPoolSize());
    }

    public static ThreadPool create(int poolSize) {
        return create(poolSize, false);
    }

    public static ThreadPool create(int poolSize, boolean keepAlive) {
        synchronized (lock) {
            ThreadPool current = instance.get();

            if (current != null && current.isManaged()) {
                if (poolSize == current.size()) {
                    return current;
                }
                current.shutdown();
            }

            ThreadPool next = BatchingThreadPool.of(poolSize, !keepAlive);
            if (next.isManaged()) {
                instance = new WeakReference<>(next);
            }

            return next;
        }
    }

    public static int defaultPoolSize() {
        return Math.max(2, Runtime.getRuntime().availableProcessors());
    }

    public static void markShutdown(ThreadPool threadPool) {
        synchronized (lock) {
            if (threadPool == instance.get()) {
                instance.clear();
            }
        }
    }

    public static void shutdownAll() {
        synchronized (lock) {
            ThreadPool pool = instance.get();
            if (pool != null) {
                pool.shutdown();
                instance.clear();
            }
        }
    }
}
