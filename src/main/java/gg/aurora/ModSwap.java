package gg.aurora;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Separate process started by {@link ModManager} while the game closes. Plain JDK only: it runs outside
 * Minecraft and Fabric. It waits for the game to exit, moves the queued jars, then optionally starts the game again.
 * <p>
 * Plan file: line 1 = game pid, then {@code MOVE\tfrom\tto}, {@code CWD\tdir} and {@code ARG\t<base64>} lines.
 * The plan holds the game's launch arguments, so it is deleted as soon as it is read.
 */
public final class ModSwap {
    private ModSwap() {}

    public static void main(String[] args) throws Exception {
        Path plan = Path.of(args[0]);
        Path log = plan.resolveSibling("swap.log");
        List<String> lines = Files.readAllLines(plan, StandardCharsets.UTF_8);
        Files.deleteIfExists(plan);
        // trace immédiate : si le processus meurt plus tard, on sait au moins qu'il a démarré
        Files.writeString(log, LocalDateTime.now() + " started\n", StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(LocalDateTime.now() + "\n");

        long pid = Long.parseLong(lines.get(0).trim());
        ProcessHandle.of(pid).ifPresent(p -> {
            try {
                p.onExit().get(2, TimeUnit.MINUTES);
            } catch (Exception ignored) {
                // still running after 2 minutes: try anyway, moves retry below
            }
        });
        Thread.sleep(700); // Windows releases file handles a moment after the process ends

        List<String> cmd = new ArrayList<>();
        Path cwd = null;
        for (String line : lines.subList(1, lines.size())) {
            String[] p = line.split("\t");
            switch (p[0]) {
                case "MOVE" -> out.append(move(Path.of(p[1]), Path.of(p[2]))).append('\n');
                case "CWD" -> cwd = Path.of(p[1]);
                case "ARG" -> cmd.add(new String(Base64.getDecoder().decode(p[1]), StandardCharsets.UTF_8));
                default -> { }
            }
        }
        if (!cmd.isEmpty()) {
            try {
                out.append(relaunch(cmd, cwd, plan.resolveSibling("relaunch.args"))).append('\n');
            } catch (Exception e) {
                out.append("Relaunch FAILED: ").append(e).append('\n');
            }
        }
        Files.writeString(log, out.toString(), StandardCharsets.UTF_8);
    }

    /**
     * Starts the game again. The launch line (hundreds of classpath entries) easily passes the 32767-character limit
     * of a Windows command line, so everything after the java executable goes into a Java argument file
     * ({@code java @file}), read by the JVM at startup and deleted right after (it holds the session token).
     */
    private static String relaunch(List<String> cmd, Path cwd, Path argFile) throws Exception {
        StringBuilder b = new StringBuilder();
        for (String arg : cmd.subList(1, cmd.size())) {
            b.append('"').append(arg.replace("\\", "\\\\").replace("\"", "\\\"")).append("\"\n");
        }
        Files.writeString(argFile, b.toString(), StandardCharsets.UTF_8);
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd.get(0), "@" + argFile.toAbsolutePath())
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
            if (cwd != null) pb.directory(cwd.toFile());
            Process game = pb.start();
            // the JVM reads the file immediately; a game that dies this early failed to start
            if (game.waitFor(8, TimeUnit.SECONDS)) return "Game exited right away, code " + game.exitValue();
            return "Game started again";
        } finally {
            Files.deleteIfExists(argFile);
        }
    }

    private static String move(Path from, Path to) throws InterruptedException {
        for (int attempt = 0; attempt < 40; attempt++) {
            try {
                if (!Files.exists(from)) return "missing " + from;
                Files.createDirectories(to.getParent());
                Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
                return "moved " + from.getFileName() + " -> " + to;
            } catch (Exception e) {
                Thread.sleep(250); // still locked
            }
        }
        return "FAILED " + from;
    }
}
