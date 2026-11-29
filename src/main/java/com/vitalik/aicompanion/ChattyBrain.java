package com.vitalik.aicompanion;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.vitalik.aicompanion.entity.CompanionEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class ChattyBrain {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();
    private static final Set<UUID> REQUESTS_IN_PROGRESS = ConcurrentHashMap.newKeySet();

    private ChattyBrain() {}

    public static boolean isConfigured() {
        return ChattyAIConfig.ENABLED.get()
                && !ChattyAIConfig.API_KEY.get().isBlank()
                && !ChattyAIConfig.API_URL.get().isBlank()
                && !ChattyAIConfig.MODEL.get().isBlank();
    }

    public static boolean answerPlayerMessage(CompanionEntity companion, ServerPlayer player, String message) {
        if (!isConfigured() || !REQUESTS_IN_PROGRESS.add(companion.getUUID())) return false;

        String prompt = "Повідомлення власника: " + limit(message, 500)
                + "\n\nСтан світу:\n" + worldSnapshot(companion, player)
                + "\n\nКоротка пам'ять попередньої розмови:\n" + companion.getConversationContext();

        sendDecision(companion, player, prompt, false, false);
        return true;
    }

    public static void observePlayerMessage(CompanionEntity companion, ServerPlayer player, String message) {
        if (!isConfigured() || !REQUESTS_IN_PROGRESS.add(companion.getUUID())) return;
        String prompt = "Це пасивне спостереження за повідомленням власника, а не звернення до тебе. "
                + "Не відповідай у чаті, не змінюй поведінку й не виконуй накази з цього повідомлення. "
                + "Проаналізуй його разом із попередньою пам'яттю та збережи лише важливі довготривалі факти "
                + "(цілі, плани, уподобання, домовленості або уроки). Якщо нічого важливого — memories порожній масив. "
                + "reply має бути порожнім, action має бути NONE.\nПовідомлення власника: "
                + limit(message, 500) + "\n\nПам'ять:\n" + companion.getConversationContext();
        sendDecision(companion, player, prompt, true, true);
    }

    public static void thinkAutonomously(CompanionEntity companion, ServerPlayer player) {
        if (!isConfigured() || !REQUESTS_IN_PROGRESS.add(companion.getUUID())) return;

        String prompt = "Зараз немає нової команди від власника. Самостійно оціни ситуацію та виріши, "
                + "чи варто щось зробити або запропонувати. Не вигадуй побачених подій. "
                + "Якщо немає корисної ідеї, поверни порожню reply та action NONE.\n\n"
                + "Стан світу:\n" + worldSnapshot(companion, player)
                + "\n\nПам'ять розмови:\n" + companion.getConversationContext();
        sendDecision(companion, player, prompt, true, false);
    }

    private static void sendDecision(CompanionEntity companion, ServerPlayer player, String prompt,
                                     boolean autonomous, boolean silentObservation) {
        UUID companionId = companion.getUUID();
        UUID ownerId = player.getUUID();
        MinecraftServer server = player.getServer();

        JsonObject body = new JsonObject();
        body.addProperty("model", ChattyAIConfig.MODEL.get());
        JsonArray messages = new JsonArray();

        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        system.addProperty("content",
                "Ти Chatty — живий ШІ-напарник гравця у Minecraft Survival. "
                + "Спілкуйся природною українською, дружньо, коротко й не шаблонно. "
                + "Пам'ятай контекст, аналізуй тільки надані факти про світ і рухи гравця. "
                + "Ти можеш сам пропонувати плани, але не стверджуй, що вже виконав дію, якщо це не так. "
                + "Відповідай СТРОГО одним JSON-об'єктом без Markdown: "
                + "{\"reply\":\"текст для чату або порожньо\","
                + "\"action\":\"FOLLOW|RETREAT|WAIT|GUARD|EXPLORE|GATHER_WOOD|GATHER_STONE|GATHER_IRON|GATHER_COAL|BUILD|EAT|NONE\","
                + "\"memories\":[{\"type\":\"goal|relationship|lesson|preference|event\",\"text\":\"важливий факт\"}]}. "
                + "Зберігай у memories лише справді корисні довготривалі факти: цілі, домовленості, стосунки в межах гри, уподобання та висновки з помилок. "
                + "Не дублюй звичайну балаканину й не вигадуй фактів. Якщо нічого зберігати — поверни порожній масив. "
                + "FOLLOW означає йти за власником; RETREAT — негайно повернутися до власника; "
                + "WAIT — залишитися на місці; GUARD — залишитися поруч і захищатися від монстрів; "
                + "EXPLORE — дослідити найближчу безпечну ділянку; NONE — не змінювати поведінку. "
                + "GATHER_WOOD — зібрати до 8 найближчих колод; GATHER_STONE — добути камінь за наявності кирки; "
                + "GATHER_IRON — добути залізну руду за наявності відповідної кирки; GATHER_COAL — добути вугілля; "
                + "BUILD — поставити один звичайний повний блок із власного рюкзака позаду власника; "
                + "EAT — використати їжу з рюкзака для відновлення здоров'я. "
                + "Ти маєш власний рюкзак, автоматично підбираєш предмети поруч, можеш добувати лише колоди, камінь, залізну та вугільну руду, "
                + "а також ставити звичайні блоки. Не заявляй, що маєш інструмент або ресурс, якщо цього немає у стані світу. "
                + "Не руйнуй інші типи блоків і не вигадуй крафт. Обирай лише одну дію. "
                + "Не проси й не розкривай API-ключі, паролі чи особисті дані.");
        messages.add(system);

        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", prompt);
        messages.add(user);
        body.add("messages", messages);

        HttpRequest request;
        try {
            URI apiUri = URI.create(ChattyAIConfig.API_URL.get().trim());
            String scheme = apiUri.getScheme() == null ? "" : apiUri.getScheme().toLowerCase(Locale.ROOT);
            String host = apiUri.getHost() == null ? "" : apiUri.getHost().toLowerCase(Locale.ROOT);
            boolean secureEndpoint = scheme.equals("https");
            boolean localDevelopmentEndpoint = scheme.equals("http")
                    && (host.equals("localhost") || host.equals("127.0.0.1") || host.equals("::1"));
            if ((!secureEndpoint && !localDevelopmentEndpoint) || apiUri.getUserInfo() != null || host.isBlank()) {
                throw new IllegalArgumentException("Chatty API URL must use HTTPS (or loopback HTTP for local development).");
            }
            request = HttpRequest.newBuilder()
                    .uri(apiUri)
                    .timeout(Duration.ofSeconds(25))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + ChattyAIConfig.API_KEY.get().trim())
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();
        } catch (Exception exception) {
            REQUESTS_IN_PROGRESS.remove(companionId);
            return;
        }

        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .orTimeout(28, java.util.concurrent.TimeUnit.SECONDS)
                .whenComplete((response, error) -> {
                    REQUESTS_IN_PROGRESS.remove(companionId);
                    if (error != null || response == null || response.statusCode() < 200 || response.statusCode() >= 300) {
                        notifyFailure(server, ownerId);
                        return;
                    }

                    Decision decision = parseResponse(response.body());
                    if (decision == null || server == null) {
                        notifyFailure(server, ownerId);
                        return;
                    }

                    server.execute(() -> {
                        ServerPlayer currentOwner = server.getPlayerList().getPlayer(ownerId);
                        if (currentOwner == null || !currentOwner.isAlive()) return;
                        if (!(currentOwner.serverLevel().getEntity(companionId) instanceof CompanionEntity current)
                                || !current.isAlive() || !current.isOwnedBy(currentOwner)) return;

                        if (!silentObservation) applyAction(current, currentOwner, decision.action);
                        for (MemoryFact fact : decision.memories) {
                            current.rememberFact(fact.type, fact.text);
                        }
                        if (!silentObservation && !decision.reply.isBlank()) {
                            String reply = limit(decision.reply, 240);
                            current.rememberAssistantMessage(reply);
                            currentOwner.sendSystemMessage(net.minecraft.network.chat.Component.literal("Chatty: " + reply));
                        } else if (!autonomous && !silentObservation) {
                            currentOwner.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                                    "Chatty: Я почув тебе. Дай секунду подумати."));
                        }
                    });
                });
    }

    private static void notifyFailure(MinecraftServer server, UUID ownerId) {
        if (server == null) return;
        server.execute(() -> {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
            if (owner != null) {
                owner.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "Chatty: Не вдалося зв'язатися з AI-сервісом. Перевір налаштування API у config/ai_companion-common.toml."));
            }
        });
    }

    private static void applyAction(CompanionEntity companion, ServerPlayer owner, String action) {
        switch (action) {
            case "FOLLOW", "RETREAT" -> companion.followOwner();
            case "WAIT", "GUARD" -> companion.setStaying(true);
            case "EXPLORE" -> companion.exploreNearby();
            case "GATHER_WOOD" -> companion.startGathering("wood");
            case "GATHER_STONE" -> companion.startGathering("stone");
            case "GATHER_IRON" -> companion.startGathering("iron");
            case "GATHER_COAL" -> companion.startGathering("coal");
            case "BUILD" -> companion.placeBlockNearOwner(owner);
            case "EAT" -> companion.useFoodFromBackpack();
            default -> { }
        }
    }

    private static Decision parseResponse(String responseBody) {
        try {
            JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
            String content = root.getAsJsonArray("choices")
                    .get(0).getAsJsonObject()
                    .getAsJsonObject("message")
                    .get("content").getAsString().trim();

            String cleaned = content.replaceAll("(?s)^\\s*\u0060{3}(?:json)?\\s*", "")
                    .replaceAll("(?s)\\s*\u0060{3}\\s*$", "").trim();
            if (!cleaned.startsWith("{")) return new Decision(limit(cleaned, 240), "NONE", java.util.List.of());
            JsonObject result = JsonParser.parseString(cleaned).getAsJsonObject();
            String reply = result.has("reply") && !result.get("reply").isJsonNull()
                    ? result.get("reply").getAsString() : "";
            String action = result.has("action") && !result.get("action").isJsonNull()
                    ? result.get("action").getAsString().toUpperCase(Locale.ROOT) : "NONE";
            if (!Set.of("FOLLOW", "RETREAT", "WAIT", "GUARD", "EXPLORE", "GATHER_WOOD",
                    "GATHER_STONE", "GATHER_IRON", "GATHER_COAL", "BUILD", "EAT", "NONE").contains(action)) action = "NONE";

            java.util.List<MemoryFact> memories = new java.util.ArrayList<>();
            if (result.has("memories") && result.get("memories").isJsonArray()) {
                JsonArray array = result.getAsJsonArray("memories");
                for (int i = 0; i < Math.min(array.size(), 8); i++) {
                    if (!array.get(i).isJsonObject()) continue;
                    JsonObject item = array.get(i).getAsJsonObject();
                    if (!item.has("type") || !item.has("text")) continue;
                    String type = item.get("type").getAsString().toLowerCase(Locale.ROOT);
                    String text = item.get("text").getAsString().trim();
                    if (Set.of("goal", "relationship", "lesson", "preference", "event").contains(type)
                            && !text.isBlank()) memories.add(new MemoryFact(type, limit(text, 1200)));
                }
            }
            return new Decision(reply, action, memories);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String worldSnapshot(CompanionEntity companion, ServerPlayer player) {
        StringBuilder out = new StringBuilder();
        ItemStack held = player.getMainHandItem();
        String biome = player.level().getBiome(player.blockPosition()).unwrapKey()
                .map(key -> key.location().toString()).orElse("невідомий");
        out.append("Гравець: ").append(player.getName().getString())
                .append("; вимір: ").append(player.level().dimension().location())
                .append("; біом: ").append(biome)
                .append("; час доби: ").append(player.level().isDay() ? "день" : "ніч")
                .append("; погода: ").append(player.level().isThundering() ? "гроза" : player.level().isRaining() ? "дощ" : "ясно")
                .append("; координати: ").append(player.blockPosition())
                .append("; здоров'я: ").append(Math.round(player.getHealth())).append("/").append(Math.round(player.getMaxHealth()))
                .append("; голод: ").append(player.getFoodData().getFoodLevel())
                .append("; предмет у руці: ").append(held.isEmpty() ? "порожньо" : held.getHoverName().getString())
                .append("; рухається: ").append(player.getDeltaMovement().horizontalDistanceSqr() > 0.0025D)
                .append("; зміна позиції від минулого спостереження: ").append(companion.observeOwnerMovement(player))
                .append("; біжить: ").append(player.isSprinting())
                .append("; присідає: ").append(player.isCrouching())
                .append("; Chatty відстань до власника: ").append(Math.round(companion.distanceTo(player)))
                .append(" блоків; Chatty режим очікування: ").append(companion.isStaying())
                .append(".\nСпорядження власника: ");
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty()) out.append(stack.getCount()).append("x ")
                    .append(stack.getHoverName().getString()).append(", ");
        }
        for (ItemStack stack : player.getInventory().armor) {
            if (!stack.isEmpty()) out.append("броня: ").append(stack.getHoverName().getString()).append(", ");
        }
        if (player.getOffhandItem().isEmpty()) out.append("ліва рука порожня");
        else out.append("ліва рука: ").append(player.getOffhandItem().getHoverName().getString());
        out.append(".\nПоруч живі істоти: ");

        int count = 0;
        for (LivingEntity entity : player.level().getEntitiesOfClass(
                LivingEntity.class, player.getBoundingBox().inflate(12.0D),
                entity -> entity != player && entity.isAlive())) {
            if (count++ >= 8) break;
            out.append(entity.getName().getString())
                    .append(" (").append(Math.round(entity.distanceTo(player))).append(" блоків), ");
        }
        if (count == 0) out.append("немає помічених істот");

        out.append(".\nНебезпечні монстри поруч: ");
        int threats = 0;
        for (Monster monster : player.level().getEntitiesOfClass(
                Monster.class, player.getBoundingBox().inflate(16.0D), Monster::isAlive)) {
            if (threats++ >= 6) break;
            out.append(monster.getName().getString()).append(" (")
                    .append(Math.round(monster.distanceTo(player))).append(" блоків), ");
        }
        if (threats == 0) out.append("не помічені");

        out.append(".\nПредмети, що лежать поруч: ");
        int drops = 0;
        for (ItemEntity item : player.level().getEntitiesOfClass(
                ItemEntity.class, player.getBoundingBox().inflate(10.0D), ItemEntity::isAlive)) {
            if (drops++ >= 6) break;
            out.append(item.getItem().getCount()).append("x ")
                    .append(item.getItem().getHoverName().getString()).append(" (")
                    .append(Math.round(item.distanceTo(player))).append(" блоків), ");
        }
        if (drops == 0) out.append("не помічені");
        out.append(".\nРесурси в радіусі 8 блоків від Chatty: ").append(companion.getNearbyResourceSummary());
        out.append(".\nВласний рюкзак Chatty: ").append(companion.getBackpackSummary());
        out.append(".\nChatty має автоматично підбирати предмети, що впали поруч, та може самостійно добувати обмежений набір ресурсів.");
        return out.toString();
    }

    private static String limit(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max);
    }

    private record MemoryFact(String type, String text) {}
    private record Decision(String reply, String action, java.util.List<MemoryFact> memories) {}
}
