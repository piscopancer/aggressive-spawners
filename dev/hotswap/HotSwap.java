package spawnerdev;

import java.io.IOException;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.tools.ToolProvider;

/** Development launcher only. No debug listener and no code in the distributable mod. */
public final class HotSwap {
    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    private static final Path SRC = ROOT.resolve("src/main/java");
    private static final Path LOG = Path.of("hotswap.log");
    private static final String PREFIX = "dev.aggressivespawners.";

    public static void premain(String args, Instrumentation vm) throws IOException {
        if (!vm.isRedefineClassesSupported()) throw new IllegalStateException("HotSwap unavailable");
        var initial = sources();
        String cp = Files.readString(ROOT.resolve("build/local/hotswap.cp")).strip();
        var worker = new Thread(() -> watch(vm, initial, cp), "Spawner HotSwap");
        worker.setDaemon(true);
        worker.start();
    }

    private static void log(String message) {
        String line = LocalTime.now().withNano(0) + " [HotSwap] " + message;
        System.out.println(line);
        try {
            Files.writeString(LOG, line + System.lineSeparator(),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println(e);
        }
    }

    // Poll small source files rather than relying on editor-specific save events.
    private static Map<Path, String> sources() throws IOException {
        var files = new TreeMap<Path, String>();
        try (var paths = Files.walk(SRC)) {
            for (Path p : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                files.put(p, Files.readString(p));
            }
        }
        return files;
    }

    private static void watch(Instrumentation vm, Map<Path, String> applied, String cp) {
        var seen = applied;
        log("Watching " + SRC + " (PID " + ProcessHandle.current().pid() + ")");
        while (true) {
            try {
                Thread.sleep(800);
                var now = sources();
                if (now.equals(seen)) continue;
                Thread.sleep(350);
                if (!now.equals(sources())) continue;
                seen = now;
                if (now.equals(applied)) {
                    log("Source matches running code.");
                    continue;
                }
                if (!now.keySet().equals(applied.keySet())) {
                    log("Source files added or removed. Restart required.");
                    continue;
                }
                List<String> changed = new ArrayList<>();
                for (Path p : now.keySet()) {
                    if (!now.get(p).equals(applied.get(p))) {
                        changed.add(SRC.relativize(p).toString().replace('\\', '.')
                            .replace('/', '.').replaceFirst("\\.java$", ""));
                    }
                }
                if (changed.stream().anyMatch(n -> !n.startsWith(PREFIX) || n.contains(".mixin."))) {
                    log("Mixin or external source changed. Restart required.");
                    continue;
                }
                if (reload(vm, now, changed, cp)) applied = now;
            } catch (InterruptedException stopped) {
                return;
            } catch (Exception | LinkageError e) {
                log("Not applied. Check the edit or restart. " + e);
            }
        }
    }

    private static boolean reload(Instrumentation vm, Map<Path, String> snapshot,
                                  List<String> changed, String cp) throws Exception {
        log("Compiling " + changed);
        Path out = Files.createTempDirectory(ROOT.resolve("build/local"), "swap-");
        try {
            var args = new ArrayList<>(List.of("-proc:none", "-encoding", "UTF-8",
                "-classpath", cp, "-d", out.toString()));
            snapshot.keySet().forEach(p -> args.add(p.toString()));
            var errors = new java.io.ByteArrayOutputStream();
            int rc = ToolProvider.getSystemJavaCompiler().run(null, null, errors, args.toArray(String[]::new));
            if (rc != 0) {
                log("Compile failed. Previous code still active. " + errors);
                return false;
            }
            if (!sources().equals(snapshot)) return false;
            Map<String, Class<?>> loaded = new HashMap<>();
            for (Class<?> c : vm.getAllLoadedClasses()) {
                if (c.getName().startsWith(PREFIX)) loaded.put(c.getName(), c);
            }
            Class<?> mod = loaded.get(PREFIX + "AggressiveSpawners");
            if (mod == null) {
                log("Waiting for NeoForge to load the mod.");
                for (int i = 0; i < 60 && mod == null; i++) {
                    Thread.sleep(1000);
                    mod = Arrays.stream(vm.getAllLoadedClasses())
                        .filter(c -> c.getName().equals(PREFIX + "AggressiveSpawners")).findFirst().orElse(null);
                }
                if (mod == null || !sources().equals(snapshot)) return false;
            }
            List<ClassDefinition> batch = new ArrayList<>();
            try (var files = Files.walk(out)) {
                for (Path p : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                    String name = out.relativize(p).toString().replace('\\', '.').replace('/', '.')
                        .replaceFirst("\\.class$", "");
                    if (!changed.contains(name.split("\\$", 2)[0])) continue;
                    Class<?> type = Class.forName(name, false, mod.getClassLoader());
                    if (!vm.isModifiableClass(type)) throw new IllegalStateException(name);
                    batch.add(new ClassDefinition(type, Files.readAllBytes(p)));
                }
            }
            if (batch.isEmpty()) throw new IllegalStateException("No matching classes");
            vm.redefineClasses(batch.toArray(ClassDefinition[]::new));
            log("Applied " + changed + " (" + batch.size() + " classes)");
            return true;
        } finally {
            try (var files = Files.walk(out)) {
                for (Path p : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
            } catch (IOException e) {
                log("Temporary output retained: " + out);
            }
        }
    }
}
