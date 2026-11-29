package com.vitalik.aicompanion;

import com.vitalik.aicompanion.entity.CompanionEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

@Mod.EventBusSubscriber(modid = AICompanionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ChattyChatEvents {

    @SubscribeEvent
    public static void onPlayerChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String original = event.getMessage().getString();

        for (var entity : player.serverLevel().getAllEntities()) {
            if (!(entity instanceof CompanionEntity companion) || !companion.isAlive()) continue;

            if (!companion.isOwnedBy(player)) {
                // Kept in the local archive, but deliberately never sent to the external AI.
                companion.rememberHeardMessage(player.getName().getString(), original);
                continue;
            }

            companion.rememberChat(original);
            captureExplicitMemory(companion, original);

            ChattyIntentParser.Intent intent = ChattyIntentParser.classify(original);
            if ((intent == ChattyIntentParser.Intent.STATUS || intent == ChattyIntentParser.Intent.GREETING)
                    && !ChattyIntentParser.addressesChatty(original)) {
                intent = ChattyIntentParser.Intent.UNKNOWN;
            }
            String reply = executeLocalIntent(companion, player, intent);
            if (reply != null) {
                companion.rememberAssistantMessage(reply);
                player.sendSystemMessage(Component.literal("Chatty: " + reply));
                continue;
            }

            // Only messages addressed to Chatty are treated as requests for a free-form AI reply.
            if (ChattyIntentParser.addressesChatty(original)) {
                if (!ChattyBrain.answerPlayerMessage(companion, player, original)) {
                    String fallback = ChattyBrain.isConfigured()
                            ? "Я почув тебе, але ще обробляю попередню думку. Повтори за мить."
                            : "Я тебе чую! Для вільної розмови потрібно налаштувати AI у config/ai_companion-common.toml. Базові команди працюють і без нього.";
                    companion.rememberAssistantMessage(fallback);
                    player.sendSystemMessage(Component.literal("Chatty: " + fallback));
                }
            } else if (ChattyAIConfig.ANALYZE_OWNER_CHAT.get()) {
                // Explicit opt-in: this sends ordinary owner messages to the configured AI provider.
                ChattyBrain.observePlayerMessage(companion, player, original);
            }
        }
    }

    private static String executeLocalIntent(CompanionEntity companion, ServerPlayer player,
                                             ChattyIntentParser.Intent intent) {
        return switch (intent) {
            case WAIT -> {
                companion.setStaying(true);
                yield "Добре, залишаюся тут. Дай знати, коли вирушимо.";
            }
            case FOLLOW -> {
                companion.followOwner();
                yield "Я з тобою! Триматимуся поруч.";
            }
            case EXPLORE -> companion.exploreNearby()
                    ? "Гаразд, трохи розвідаю місцевість."
                    : "Не можу зараз знайти безпечний шлях для розвідки.";
            case GATHER_WOOD -> companion.startGathering("wood")
                    ? "Знайду найближчі колоди й принесу деревину."
                    : "Поруч не бачу деревини, яку можу добути.";
            case GATHER_STONE -> companion.startGathering("stone")
                    ? "Пошукаю камінь. Для видобування потрібна кирка в моєму рюкзаку."
                    : "Поруч не бачу каменю для видобування.";
            case GATHER_IRON -> companion.startGathering("iron")
                    ? "Пошукаю залізну руду. Мені знадобиться відповідна кирка."
                    : "Поруч не бачу залізної руди.";
            case GATHER_COAL -> companion.startGathering("coal")
                    ? "Пошукаю вугільну руду. Мені знадобиться відповідна кирка."
                    : "Поруч не бачу вугільної руди.";
            case BUILD -> companion.placeBlockNearOwner(player)
                    ? "Поставив блок із власного рюкзака."
                    : "Не можу поставити блок тут: потрібен вільний простір і звичайний будівельний блок у моєму рюкзаку.";
            case EAT -> companion.useFoodFromBackpack()
                    ? "Перекусив і трохи відновив здоров'я."
                    : "У мене немає їжі або зараз не потрібно відновлювати здоров'я.";
            case INVENTORY -> "У моєму рюкзаку: " + companion.getBackpackSummary() + ".";
            case GIVE -> {
                int returned = companion.returnBackpackToOwner(player);
                yield returned > 0 ? "Повернув тобі " + returned + " предмет(ів)."
                        : "Не зміг передати предмети: рюкзак порожній або твій інвентар заповнений.";
            }
            case STATUS -> companion.isStaying()
                    ? "Зараз чекаю тут і стежу за місцевістю."
                    : "Я поруч і спостерігаю за тим, що відбувається.";
            case GREETING -> "Привіт! Радий тебе чути. Що сьогодні робитимемо?";
            case UNKNOWN -> null;
        };
    }

    private static void captureExplicitMemory(CompanionEntity companion, String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        String trimmed = message.trim();
        if (lower.contains("запам'ятай") || lower.contains("запамятай")
                || lower.contains("пам'ятай, що") || lower.contains("памятай що")) {
            companion.rememberFact("preference", trimmed);
        } else if (lower.contains("моя ціль") || lower.contains("наша ціль")
                || lower.contains("моя мета") || lower.contains("наша мета")) {
            companion.rememberFact("goal", trimmed);
        } else if (lower.contains("ми друзі") || lower.contains("ти мій напарник")
                || lower.contains("ти моя напарниця") || lower.contains("наша команда")) {
            companion.rememberFact("relationship", trimmed);
        } else if (lower.contains("я помилився") || lower.contains("ми помилилися")
                || lower.contains("наступного разу") && lower.contains("треба")) {
            companion.rememberFact("lesson", trimmed);
        }
    }
}
