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

package com.terraforged.engine.serialization.serializer.cereal;

import com.terraforged.cereal.value.DataList;
import com.terraforged.cereal.value.DataObject;
import com.terraforged.cereal.value.DataValue;
import com.terraforged.engine.serialization.serializer.AbstractWriter;

public class CerealWriter extends AbstractWriter<DataValue, DataObject, DataList, CerealWriter> {

    @Override
    protected CerealWriter self() {
        return this;
    }

    @Override
    protected boolean isObject(DataValue value) {
        return value.isObj();
    }

    @Override
    protected boolean isArray(DataValue value) {
        return value.isList();
    }

    @Override
    protected void add(DataObject parent, String key, DataValue value) {
        parent.add(key, value);
    }

    @Override
    protected void add(DataList parent, DataValue value) {
        parent.add(value);
    }

    @Override
    protected DataObject createObject() {
        return new DataObject();
    }

    @Override
    protected DataList createArray() {
        return new DataList();
    }

    @Override
    protected DataValue closeObject(DataObject o) {
        return o;
    }

    @Override
    protected DataValue closeArray(DataList a) {
        return a;
    }

    @Override
    protected DataValue create(String value) {
        return DataValue.of(value);
    }

    @Override
    protected DataValue create(int value) {
        return DataValue.of(value);
    }

    @Override
    protected DataValue create(float value) {
        return DataValue.of(value);
    }

    @Override
    protected DataValue create(boolean value) {
        return DataValue.of(value);
    }
}
