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

package com.terraforged.engine.serialization.serializer;

public abstract class AbstractWriter<T, O, A, S extends AbstractWriter<T, ?, ?, ?>> implements Writer {

    private final Context root = new Context(null);

    private String name = "";
    private Context context = root;

    public T get() {
        return root.build();
    }

    @Override
    public S name(String name) {
        this.name = name;
        return self();
    }

    @Override
    public S beginObject() {
        return begin(createObject(), null);
    }

    @Override
    public S endObject() {
        return end();
    }

    @Override
    public S beginArray() {
        return begin(null, createArray());
    }

    @Override
    public S endArray() {
        return end();
    }

    @Override
    public S value(String value) {
        return append(create(value));
    }

    @Override
    public S value(float value) {
        return append(create(value));
    }

    @Override
    public S value(int value) {
        return append(create(value));
    }

    @Override
    public S value(boolean value) {
        return append(create(value));
    }

    private S begin(O object, A array) {
        if (root.isPresent()) {
            // add child object/array
            context = new Context(context);
            context.set(name, object, array);
        } else {
            // set the root object/array
            root.set(name, object, array);
        }
        return self();
    }

    private S end() {
        if (context != root && context.isPresent()) {
            String name = context.name;
            T value = context.build();
            context = context.parent;
            append(name, value);
        }
        return self();
    }

    private S append(T value) {
        return append(name, value);
    }

    private S append(String name, T value) {
        if (context.objectValue != null) {
            add(context.objectValue, name, value);
        } else if (context.arrayValue != null) {
            add(context.arrayValue, value);
        }
        return self();
    }

    protected abstract S self();

    protected abstract boolean isObject(T value);

    protected abstract boolean isArray(T value);

    protected abstract void add(O parent, String key, T value);

    protected abstract void add(A parent, T value);

    protected abstract O createObject();

    protected abstract A createArray();

    protected abstract T closeObject(O o);

    protected abstract T closeArray(A a);

    protected abstract T create(String value);

    protected abstract T create(int value);

    protected abstract T create(float value);

    protected abstract T create(boolean value);

    private class Context {

        private final Context parent;

        private String name;
        private O objectValue;
        private A arrayValue;

        private Context(Context root) {
            this.parent = root != null ? root : this;
        }

        private T build() {
            if (objectValue != null) {
                return closeObject(objectValue);
            }
            if (arrayValue != null) {
                return closeArray(arrayValue);
            }
            return null;
        }

        private void set(String n, O o, A a) {
            name = n;
            objectValue = o;
            arrayValue = a;
        }

        private boolean isPresent() {
            return objectValue != null || arrayValue != null;
        }
    }
}
