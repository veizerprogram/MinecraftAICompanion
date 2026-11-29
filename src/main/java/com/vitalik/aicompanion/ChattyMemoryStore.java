package com.vitalik.aicompanion;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.io.IOException;
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * Append-only, per-companion memory archive stored inside the current world save:
 * <world>/chatty_memory/<companion-uuid>.jsonl
 */
public final class ChattyMemoryStore {
    public static final int MAX_RAM_RECORDS = 512;

    public record MemoryRecord(String type, String text) {}

    private ChattyMemoryStore() {}

    private static Path archivePath(Entity entity) throws IOException {
        if (!(entity.level() instanceof ServerLevel serverLevel)) {
            throw new IOException("Chatty memory is only available on the logical server");
        }
        Path directory = serverLevel.getServer().getWorldPath(LevelResource.ROOT).resolve("chatty_memory");
        Files.createDirectories(directory);
        return directory.resolve(entity.getUUID() + ".jsonl");
    }

    public static List<MemoryRecord> load(Entity entity) {
        Deque<String> recentLines = new ArrayDeque<>();
        List<MemoryRecord> records = new ArrayList<>();
        try {
            Path file = archivePath(entity);
            if (!Files.exists(file)) return records;

            // Keep only the latest 512 raw lines in memory; never read a lifetime archive all at once.
            try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (recentLines.size() == MAX_RAM_RECORDS) recentLines.removeFirst();
                    recentLines.addLast(line);
                }
            }

            for (String line : recentLines) {
                try {
                    JsonObject json = JsonParser.parseString(line).getAsJsonObject();
                    String type = json.has("type") ? json.get("type").getAsString() : "event";
                    String text = json.has("text") ? json.get("text").getAsString() : "";
                    if (!text.isBlank()) records.add(new MemoryRecord(type, text));
                } catch (Exception ignored) {
                    // A malformed line is skipped; the rest of the archive remains usable.
                }
            }
        } catch (Exception exception) {
            System.err.println("[Chatty] Не вдалося прочитати архів пам'яті: " + exception.getMessage());
        }
        return records;
    }

    public static void append(Entity entity, String type, String text) {
        if (text == null || text.isBlank()) return;
        try {
            Path file = archivePath(entity);
            JsonObject json = new JsonObject();
            json.addProperty("time", Instant.now().toString());
            json.addProperty("companion", entity.getUUID().toString());
            json.addProperty("type", type == null ? "event" : type);
            json.addProperty("text", text.length() > 2000 ? text.substring(0, 2000) : text);
            Files.writeString(file, json + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
        } catch (Exception exception) {
            System.err.println("[Chatty] Не вдалося записати архів пам'яті: " + exception.getMessage());
        }
    }

    public static Path getArchivePath(Entity entity) throws IOException {
        return archivePath(entity);
    }
}
