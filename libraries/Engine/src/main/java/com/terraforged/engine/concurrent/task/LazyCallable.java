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

package com.terraforged.engine.concurrent.task;

import com.terraforged.engine.concurrent.thread.ThreadPool;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.StampedLock;
import java.util.function.Function;
import java.util.function.Supplier;

public abstract class LazyCallable<T> implements Callable<T>, Future<T>, Supplier<T> {

    private final StampedLock lock = new StampedLock();

    protected volatile T value = null;

    @Override
    public final T call() {
        // Attempt to read without locking
        final long optRead = lock.tryOptimisticRead();
        T result = this.value;
        if (lock.validate(optRead) && result != null) {
            return result;
        }

        // Optimistic read may have failed due to an in-progress write. Getting a full read lock this
        // time blocks until writing is done.
        final long read = lock.readLock();
        try {
            result = this.value;
            if (result != null) {
                return result;
            }
        } finally {
            lock.unlockRead(read);
        }

        // Confirmed that the value is null so we need to obtain a write lock and create the instance.
        final long write = lock.writeLock();
        try {
            // If another thread had the write lock before us then the value may have have been computed so
            // do another null check before calling create().
            result = this.value;
            if (result == null) {
                result = create();
                Objects.requireNonNull(result);
                this.value = result;
            }
            return result;
        } finally {
            lock.unlockWrite(write);
        }
    }

    @Override
    public final boolean cancel(boolean mayInterruptIfRunning) {
        // not supported
        return false;
    }

    @Override
    public final boolean isCancelled() {
        // not supported
        return false;
    }

    @Override
    public boolean isDone() {
        long optRead = lock.tryOptimisticRead();
        boolean done = this.value != null;
        if (lock.validate(optRead)) {
            return done;
        }

        long read = lock.readLock();
        try {
            return this.value != null;
        } finally {
            lock.unlockRead(read);
        }
    }

    @Override
    public T get() {
        return call();
    }

    @Override
    public T get(long timeout, TimeUnit unit) {
        // not supported
        return call();
    }

    public <V> LazyCallable<V> then(ThreadPool executor, Function<T, V> function) {
        return callAsync(() -> function.apply(get()), executor);
    }

    protected abstract T create();

    public static class CallableAdapter<T> extends LazyCallable<T> {

        private final Callable<T> callable;

        public CallableAdapter(Callable<T> callable) {
            this.callable = callable;
        }

        @Override
        protected T create() {
            try {
                return callable.call();
            } catch (Throwable t) {
                t.printStackTrace();
                return null;
            }
        }
    }

    public static class FutureAdapter<T> extends LazyCallable<T> {

        private final Future<T> future;

        FutureAdapter(Future<T> future) {
            this.future = future;
        }

        @Override
        public boolean isDone() {
            return future.isDone();
        }

        @Override
        protected T create() {
            try {
                return future.get();
            } catch (Throwable t) {
                t.printStackTrace();
                return null;
            }
        }
    }

    public static class RunnableAdapter extends LazyCallable<Void> {

        private final Runnable runnable;

        RunnableAdapter(Runnable runnable) {
            this.runnable = runnable;
        }

        @Override
        protected Void create() {
            runnable.run();
            return null;
        }
    }

    public static class CompleteAdapter<T> extends LazyCallable<T> {

        private final Callable<T> callable;

        public CompleteAdapter(Callable<T> callable) {
            this.callable = callable;
        }

        @Override
        protected T create() {
            try {
                return callable.call();
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        public boolean isDone() {
            return true;
        }
    }

    public static LazyCallable<Void> adapt(Runnable runnable) {
        return new LazyCallable.RunnableAdapter(runnable);
    }

    public static <T> LazyCallable<T> adapt(Callable<T> callable) {
        if (callable instanceof LazyCallable) {
            return (LazyCallable<T>) callable;
        }
        return new LazyCallable.CallableAdapter<>(callable);
    }

    public static <T> LazyCallable<T> adaptComplete(Callable<T> callable) {
        return new CompleteAdapter<>(callable);
    }

    public static <T> LazyCallable<T> callAsync(Callable<T> callable, ThreadPool executor) {
        return new FutureAdapter<>(executor.submit(callable));
    }
}
