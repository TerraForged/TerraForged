import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.Map;
import java.util.IdentityHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public class StageAgent {
    public static void agentmain(String arguments, Instrumentation instrumentation) throws Exception {
        String[] options = arguments.split("\\|", -1);
        Path output = Path.of(options[0]);
        Files.createDirectories(output);
        Class<?> hooks = Arrays.stream(instrumentation.getAllLoadedClasses())
                .filter(type -> type.getName().equals("net.neoforged.neoforge.server.ServerLifecycleHooks"))
                .findFirst().orElseThrow();
        Object server = call(hooks, "getCurrentServer");
        CompletableFuture<Void> completion = new CompletableFuture<>();
        call(server, "execute", (Runnable) () -> {
            try {
                run(server, options, output);
                completion.complete(null);
            } catch (Throwable error) {
                completion.completeExceptionally(error);
            }
        });
        completion.get(180, TimeUnit.SECONDS);
    }

    private static void run(Object server, String[] options, Path output) throws Exception {
        Object level = call(server, "overworld");
        Object source = call(level, "getChunkSource");
        Object generator = call(source, "getGenerator");
        if (options.length > 3 && options[3].equals("SNAPSHOT")) {
            snapshotOnly(source, generator, options, output);
            return;
        }
        Object caveGenerator = field(field(generator, "biomeGenerator"), "noiseCaveGenerator");
        Object cache = field(caveGenerator, "cache");
        ClassLoader loader = generator.getClass().getClassLoader();
        Class<?> statusClass = Class.forName("net.minecraft.world.level.chunk.status.ChunkStatus", true, loader);
        String stage = options.length > 2 ? options[2] : "CARVERS";
        Object status = statusClass.getField(stage).get(null);
        int seed = ((Number) call(level, "getSeed")).intValue();
        Object lookup = call(caveGenerator, "createCarverChunk");
        Object biomeSource = call(generator, "getBiomeSource");
        Object[] configs = (Object[]) field(caveGenerator, "caves");
        int assertions = 0;
        for (int origin : new int[]{-8, 2048}) {
            for (int offset = 15; offset >= 0; offset--) {
                for (Object config : configs) {
                    Object expected = call(biomeSource, "getUnderGroundBiome", call(config, "getSeed"), origin, origin, call(config, "getType"));
                    Object actual = call(lookup, "getBiome", origin + offset % 4, origin + offset / 4, config, generator);
                    if (expected != actual) throw new AssertionError("Config/quart cache mismatch");
                    assertions++;
                }
            }
        }
        Files.writeString(output.resolve("quart-check.json"), "{\"assertions\":" + assertions + ",\"passed\":true}\n");
        if (stage.equals("FEATURES") && options.length > 3
                && (options[3].equals("WARM") || options[3].equals("COLD"))) {
            Object carvers = statusClass.getField("CARVERS").get(null);
            int cached = 0;
            int nonempty = 0;
            for (String coordinate : options[1].split(";")) {
                String[] pair = coordinate.split(",");
                call(source, "getChunk", Integer.parseInt(pair[0]), Integer.parseInt(pair[1]), carvers, true);
            }
            for (String coordinate : options[1].split(";")) {
                String[] pair = coordinate.split(",");
                Object chunk = call(source, "getChunk", Integer.parseInt(pair[0]), Integer.parseInt(pair[1]), carvers, true);
                Object retained = call(cache, "get", call(chunk, "getPos"));
                if (retained != null) {
                    cached++;
                    if (metadata(caveGenerator, retained).contains("ResourceKey")) nonempty++;
                }
            }
            if (cached != options[1].split(";").length || nonempty == 0) {
                throw new AssertionError("Warm target cave metadata coverage is incomplete");
            }
            if (options[3].equals("COLD")) {
                call(cache, "clear");
                call(field(field(generator, "terrainCache"), "cache"), "clear");
            }
            Files.writeString(output.resolve("cache-mode.json"), "{\"mode\":\"" + options[3]
                    + "\",\"cached_targets\":" + cached + ",\"nonempty_targets\":" + nonempty
                    + ",\"cache_entries_before_features\":" + call(cache, "size") + "}\n");
        }
        if (stage.equals("FEATURES")) {
            for (String coordinate : options[1].split(";")) {
                String[] pair = coordinate.split(",");
                call(source, "getChunk", Integer.parseInt(pair[0]), Integer.parseInt(pair[1]), status, true);
            }
        }
        for (String coordinate : options[1].split(";")) {
            String[] pair = coordinate.split(",");
            int x = Integer.parseInt(pair[0]);
            int z = Integer.parseInt(pair[1]);
            Object chunk = call(source, "getChunk", x, z, status, true);
            String before = snapshot(chunk);
            Object position = call(chunk, "getPos");
            Object retained = call(cache, "get", position);
            String warm = retained == null ? "absent" : metadata(caveGenerator, retained);
            int capacity = (Integer) field(cache, "generationCapacity") * 2;
            Object dummy = call(caveGenerator, "createCarverChunk");
            Function<Object, Object> factory = ignored -> dummy;
            for (int i = 0; i <= capacity; i++) {
                Object key = position.getClass().getConstructor(int.class, int.class).newInstance(1000000 + i, 1000000);
                call(cache, "computeIfAbsent", key, factory);
            }
            boolean evicted = call(cache, "get", position) == null;
            String retainedAfterEviction = retained == null ? "absent" : metadata(caveGenerator, retained);
            call(cache, "clear");
            call(field(field(generator, "terrainCache"), "cache"), "clear");
            Object rebuilt = call(caveGenerator, "getPostCarveChunk", seed, chunk, generator);
            String cold = metadata(caveGenerator, rebuilt);
            ArrayList<long[]> heightmaps = new ArrayList<>();
            ArrayList<long[]> originals = new ArrayList<>();
            for (Object entry : (Iterable<?>) call(chunk, "getHeightmaps")) {
                long[] data = (long[]) call(((Map.Entry<?, ?>) entry).getValue(), "getRawData");
                heightmaps.add(data);
                originals.add(data.clone());
                Arrays.fill(data, 0L);
            }
            String perturbed;
            try {
                Object changed = call(caveGenerator, "getPostCarveChunk", seed, chunk, generator);
                perturbed = metadata(caveGenerator, changed);
            } finally {
                for (int i = 0; i < heightmaps.size(); i++) {
                    System.arraycopy(originals.get(i), 0, heightmaps.get(i), 0, originals.get(i).length);
                }
            }
            String after = snapshot(chunk);
            String report = "position=" + coordinate + "\nstatus=" + call(chunk, "getPersistedStatus")
                    + "\nbefore=" + before + "\nafter=" + after + "\nevicted=" + evicted + "\nwarm=" + warm + "\nretained=" + retainedAfterEviction + "\ncold=" + cold + "\nperturbed=" + perturbed + "\n";
            Files.writeString(output.resolve(x + "_" + z + ".txt"), report);
        }
    }

    private static void snapshotOnly(Object source, Object generator, String[] options, Path output) throws Exception {
        Class<?> statusClass = Class.forName("net.minecraft.world.level.chunk.status.ChunkStatus", true, generator.getClass().getClassLoader());
        Object status = statusClass.getField(options[2]).get(null);
        for (String coordinate : options[1].split(";")) {
            String[] pair = coordinate.split(",");
            call(source, "getChunk", Integer.parseInt(pair[0]), Integer.parseInt(pair[1]), status, true);
        }
        for (String coordinate : options[1].split(";")) {
            String[] pair = coordinate.split(",");
            Object chunk = call(source, "getChunk", Integer.parseInt(pair[0]), Integer.parseInt(pair[1]), status, true);
            String hash = snapshot(chunk);
            Files.writeString(output.resolve(pair[0] + "_" + pair[1] + ".txt"),
                    "position=" + coordinate + "\nstatus=" + call(chunk, "getPersistedStatus")
                            + "\nbefore=" + hash + "\nafter=" + hash
                            + "\nmode=snapshot\nevicted=not-tested\nwarm=absent\nretained=absent\ncold=snapshot-only\nperturbed=snapshot-only\n");
        }
    }

    private static String metadata(Object generator, Object carver) throws Exception {
        StringBuilder result = new StringBuilder();
        Object[] caves = (Object[]) field(generator, "caves");
        for (int i = 0; i < caves.length; i++) {
            result.append(i).append(':').append(call(caves[i], "getType")).append(':');
            Object list = call(carver, "getBiomes", caves[i]);
            if (list != null) {
                int size = (Integer) call(list, "size");
                for (int j = 0; j < size; j++) {
                    Object holder = call(list, "get", j);
                    result.append(call(holder, "unwrapKey")).append(',');
                }
            }
            result.append(';');
        }
        return result.toString();
    }

    private static String snapshot(Object chunk) throws Exception {
        MessageDigest blocks = MessageDigest.getInstance("SHA-256");
        MessageDigest biomes = MessageDigest.getInstance("SHA-256");
        IdentityHashMap<Object, byte[]> states = new IdentityHashMap<>();
        for (Object section : (Object[]) call(chunk, "getSections")) {
            Method blockState = section.getClass().getMethod("getBlockState", int.class, int.class, int.class);
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        Object state = blockState.invoke(section, x, y, z);
                        byte[] encoded = states.computeIfAbsent(state, key -> key.toString().getBytes(StandardCharsets.UTF_8));
                        blocks.update(encoded);
                    }
                }
            }
            for (int y = 0; y < 4; y++) {
                for (int z = 0; z < 4; z++) {
                    for (int x = 0; x < 4; x++) {
                        Object holder = call(section, "getNoiseBiome", x, y, z);
                        biomes.update(call(holder, "unwrapKey").toString().getBytes(StandardCharsets.UTF_8));
                    }
                }
            }
        }
        return HexFormat.of().formatHex(blocks.digest()) + "/" + HexFormat.of().formatHex(biomes.digest());
    }

    private static Object field(Object object, String name) throws Exception {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(object);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object call(Object object, String name, Object... arguments) throws Exception {
        Class<?> initial = object instanceof Class<?> type ? type : object.getClass();
        for (Class<?> type = initial; type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (!method.getName().equals(name) || method.getParameterCount() != arguments.length) continue;
                Class<?>[] parameters = method.getParameterTypes();
                boolean matches = true;
                for (int i = 0; i < arguments.length; i++) {
                    Class<?> parameter = parameters[i];
                    if (parameter == int.class) parameter = Integer.class;
                    if (parameter == boolean.class) parameter = Boolean.class;
                    if (!parameter.isInstance(arguments[i])) matches = false;
                }
                if (!matches) continue;
                method.setAccessible(true);
                return method.invoke(object instanceof Class<?> ? null : object, arguments);
            }
        }
        throw new NoSuchMethodException(initial.getName() + "." + name);
    }
}
