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

import com.terraforged.engine.Engine;
import com.terraforged.engine.serialization.annotation.Comment;
import com.terraforged.engine.serialization.annotation.Limit;
import com.terraforged.engine.serialization.annotation.Name;
import com.terraforged.engine.serialization.annotation.NoName;
import com.terraforged.engine.serialization.annotation.Rand;
import com.terraforged.engine.serialization.annotation.Range;
import com.terraforged.engine.serialization.annotation.Restricted;
import com.terraforged.engine.serialization.annotation.Serializable;
import com.terraforged.engine.serialization.annotation.Sorted;
import com.terraforged.engine.serialization.annotation.Unstable;
import com.terraforged.engine.util.NameUtil;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Collectors;

public class Serializer {

    public static final char META_PREFIX = '#';
    public static final String HIDE = META_PREFIX + "hide";

    public static final String KEY = "key";
    public static final String ORDER = "order";
    public static final String DISPLAY = "display";

    public static final String NO_NAME = "noname";
    public static final String COMMENT = "comment";

    public static final String RANDOM = "random";
    public static final String OPTIONS = "options";
    public static final String BOUND_MIN = "min";
    public static final String BOUND_MAX = "max";
    public static final String LINK_PAD = "pad";
    public static final String LINK_LOWER = "limit_lower";
    public static final String LINK_UPPER = "limit_upper";
    public static final String RESTRICTED = "restricted";
    public static final String RESTRICTED_NAME = "name";
    public static final String RESTRICTED_OPTIONS = "options";

    public static void serialize(Object object, Writer writer) throws IllegalAccessException {
        serialize(object, writer, true);
    }

    public static void serialize(Object object, Writer writer, boolean meta) throws IllegalAccessException {
        serialize(object, writer, "", meta);
    }

    public static void serialize(Object object, Writer writer, String parentId, boolean meta) throws IllegalAccessException {
        if (object instanceof Map) {
            serializeMap((Map<?, ?>) object, writer, parentId, meta, false);
        } else if (object.getClass().isArray()) {
            writer.beginArray();
            int length = Array.getLength(object);
            for (int i = 0; i < length; i++) {
                Object element = Array.get(object, i);
                serialize(element, writer);
            }
            writer.endArray();
        } else if (!object.getClass().isPrimitive()) {
            int order = 0;
            writer.beginObject();
            for (Field field : object.getClass().getFields()) {
                if (Serializer.isSerializable(field)) {
                    field.setAccessible(true);
                    write(object, field, order, writer, parentId, meta);
                    order++;
                } else if (meta && Serializer.isHideMarker(field)) {
                    writer.name(HIDE).value((boolean) field.get(object));
                }
            }
            writer.endObject();
        }
    }

    private static void write(Object object, Field field, int order, Writer writer, String parentId, boolean meta) throws IllegalAccessException {
        if (field.getType() == int.class) {
            writer.name(field.getName()).value((int) field.get(object));
            writeMeta(field, order, writer, parentId, meta);
            return;
        }
        if (field.getType() == float.class) {
            writer.name(field.getName()).value((float) field.get(object));
            writeMeta(field, order, writer, parentId, meta);
            return;
        }
        if (field.getType() == String.class) {
            writer.name(field.getName()).value((String) field.get(object));
            writeMeta(field, order, writer, parentId, meta);
            return;
        }
        if (field.getType() == boolean.class) {
            writer.name(field.getName()).value((boolean) field.get(object));
            writeMeta(field, order, writer, parentId, meta);
            return;
        }
        if (field.getType().isEnum()) {
            writer.name(field.getName()).value(((Enum<?>) field.get(object)).name());
            writeMeta(field, order, writer, parentId, meta);
            return;
        }
        if (field.getType().isArray()) {
            if (field.getType().getComponentType().isAnnotationPresent(Serializable.class)) {
                writer.name(field.getName());
                serialize(field.get(object), writer, getKeyName(parentId, field), meta);
                writeMeta(field, order, writer, parentId, meta);
            }
            return;
        }
        if (Map.class.isAssignableFrom(field.getType())) {
            Class<?> valueType = getMapValueType(field);
            if (valueType != null && valueType.isAnnotationPresent(Serializable.class)) {
                writer.name(field.getName());
                serializeMap((Map<?, ?>) field.get(object), writer, parentId, meta, field.isAnnotationPresent(Sorted.class));
                writeMeta(field, order, writer, parentId, meta);
            }
            return;
        }
        if (field.getType().isAnnotationPresent(Serializable.class)) {
            writer.name(field.getName());
            String parent = getKeyName(parentId, field);
            serialize(field.get(object), writer, parent, meta);
            writeMeta(field, order, writer, parentId, meta);
        }
    }

    private static void serializeMap(Map<?, ?> map, Writer writer, String parentId, boolean meta, boolean sorted) throws IllegalAccessException {
        writer.beginObject();

        Collection<? extends Map.Entry<?, ?>> entries = map.entrySet();

        if (sorted) {
            entries = entries.stream()
                    .sorted(Comparator.comparing(e -> e.getKey().toString()))
                    .collect(Collectors.toList());
        }

        int order = 0;
        for (Map.Entry<?, ?> e : entries) {
            String name = e.getKey().toString();
            writer.name(name);
            serialize(e.getValue(), writer, parentId, meta);
            writeMapEntryMeta(name, order, writer, meta);
            order++;
        }

        writer.endObject();
    }

    private static void writeMeta(Field field, int order, Writer writer, String parentId, boolean meta) throws IllegalAccessException {
        if (!meta) {
            return;
        }

        writer.name(META_PREFIX + field.getName()).beginObject();
        writer.name(ORDER).value(order);
        writer.name(KEY).value(getKeyName(parentId, field));
        writer.name(DISPLAY).value(getDisplayName(field));

        Range range = field.getAnnotation(Range.class);
        if (range != null) {
            if (field.getType() == int.class) {
                writer.name(BOUND_MIN).value((int) range.min());
                writer.name(BOUND_MAX).value((int) range.max());
            } else {
                writer.name(BOUND_MIN).value(range.min());
                writer.name(BOUND_MAX).value(range.max());
            }
        }

        Rand seed = field.getAnnotation(Rand.class);
        if (seed != null) {
            writer.name(RANDOM).value(1);
        }

        Comment comment = field.getAnnotation(Comment.class);
        if (comment != null) {
            writer.name(COMMENT);
            writer.value(getComment(comment));
        }

        NoName noName = field.getAnnotation(NoName.class);
        if (noName != null) {
            writer.name(NO_NAME);
            writer.value(true);
        }

        Limit limit = field.getAnnotation(Limit.class);
        if (limit != null) {
            writer.name(LINK_LOWER);
            writer.value(limit.lower());

            writer.name(LINK_UPPER);
            writer.value(limit.upper());

            writer.name(LINK_PAD);
            writer.value(limit.pad());
        }

        Restricted restricted = field.getAnnotation(Restricted.class);
        if (restricted != null) {
            writer.name(RESTRICTED);
            writer.beginObject();
            {
                writer.name(RESTRICTED_NAME);
                writer.value(restricted.name());

                writer.name(RESTRICTED_OPTIONS);
                writer.beginArray();
                for (String value : restricted.value()) {
                    writer.value(value);
                }
                writer.endArray();
            }
            writer.endObject();
        }

        if (field.getType() == boolean.class) {
            writer.name(OPTIONS);
            writer.beginArray();
            writer.value(true);
            writer.value(false);
            writer.endArray();
        }

        if (field.getType().isEnum()) {
            writer.name(OPTIONS);
            writer.beginArray();
            for (Enum<?> o : field.getType().asSubclass(Enum.class).getEnumConstants()) {
                if (isValidOption(o)) {
                    writer.value(o.name());
                }
            }
            writer.endArray();
        }

        writer.endObject();
    }

    private static void writeMapEntryMeta(String name, int order, Writer writer, boolean meta) {
        if (!meta) {
            return;
        }
        writer.name(META_PREFIX + name);
        writer.beginObject();
        writer.name(ORDER).value(order);
        writer.name(KEY).value(name);
        writer.name(DISPLAY).value(name);
        writer.endObject();
    }

    private static String getDisplayName(Field field) {
        Name nameMeta = field.getAnnotation(Name.class);
        String name = nameMeta == null ? field.getName() : nameMeta.value();
        return NameUtil.toDisplayName(name);
    }

    private static String getKeyName(String parent, Field field) {
        Name nameMeta = field.getAnnotation(Name.class);
        String name = nameMeta == null ? field.getName() : nameMeta.value();
        return NameUtil.toTranslationKey(parent, name);
    }

    private static String getComment(Comment comment) {
        return String.join("\n", comment.value());
    }

    private static boolean isValidOption(Enum<?> value) {
        // ie the 'unstable' flag is not present
        if (Engine.ENFORCE_STABLE_OPTIONS) {
            try {
                Class<?> type = value.getDeclaringClass();
                Field field = type.getDeclaredField(value.name());
                // ie must not have the unstable annotation
                return !field.isAnnotationPresent(Unstable.class);
            } catch (NoSuchFieldException e) {
                e.printStackTrace();
                // BIG trouble if the enum field is missing...
                return false;
            }
        }
        return true;
    }

    protected static Class<?> getMapValueType(Field field) {
        ParameterizedType genericType = (ParameterizedType) field.getGenericType();
        Type[] types = genericType.getActualTypeArguments();
        if (types.length == 2) {
            return (Class<?>) types[1];
        }
        return null;
    }

    protected static boolean isSerializable(Field field) {
        int modifiers = field.getModifiers();
        return Modifier.isPublic(modifiers)
                && !Modifier.isFinal(modifiers)
                && !Modifier.isStatic(modifiers)
                && !Modifier.isTransient(modifiers);
    }

    protected static boolean isHideMarker(Field field) {
        int modifiers = field.getModifiers();
        return Modifier.isPublic(modifiers)
                && !Modifier.isFinal(modifiers)
                && !Modifier.isStatic(modifiers)

                && Modifier.isTransient(modifiers)
                && field.getType() == boolean.class;
    }
}
