import com.terraforged.mod.util.FileUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.ZipFile;

public class Check {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        Path source = Files.createDirectories(root.resolve("source/nested"));
        byte[] data = new byte[1024];
        for (int i = 0; i < data.length; i++) data[i] = (byte) i;
        Files.write(source.resolve("binary.png"), data);
        Path archive = root.resolve("pack.zip");
        FileUtil.createZipCopy(root.resolve("source"), ".", archive);
        try (var zip = new ZipFile(archive.toFile())) {
            try (var input = zip.getInputStream(zip.getEntry("nested/binary.png"))) {
                if (!Arrays.equals(data, input.readAllBytes())) throw new AssertionError("Binary data changed");
            }
        }
        Path copied = root.resolve("copied");
        FileUtil.createDirCopy(archive, "/", copied);
        if (!Arrays.equals(data, Files.readAllBytes(copied.resolve("nested/binary.png")))) {
            throw new AssertionError("Archive extraction changed bytes");
        }
        boolean propagated = false;
        try {
            FileUtil.walkDir(root.resolve("source"), ".", (fs, base, file) -> {
                throw new IOException("expected");
            });
        } catch (IOException expected) {
            propagated = true;
        }
        if (!propagated) throw new AssertionError("Missing IOException");
        System.out.println("Binary datapack round-trip and I/O propagation passed");
    }
}
