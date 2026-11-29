package com.vitalik.aicompanion;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

/** Flexible offline intent recognition for common Ukrainian and English phrases. */
public final class ChattyIntentParser {
    public enum Intent { FOLLOW, WAIT, EXPLORE, GATHER_WOOD, GATHER_STONE, GATHER_IRON, GATHER_COAL, BUILD, EAT, INVENTORY, GIVE, STATUS, GREETING, UNKNOWN }
    private static final Set<String> NAMES = Set.of("chatty", "чатті", "чатти", "чатік", "чатик", "чати");
    private static final Set<String> NEGATIONS = Set.of("не", "ніколи", "don't", "dont", "never");
    private ChattyIntentParser() {}

    public static Intent classify(String message) {
        String[] words = normalize(message).split(" ");
        if (words.length == 0 || (words.length == 1 && words[0].isBlank())) return Intent.UNKNOWN;
        if (hasAny(words, "стій", "стой", "почека", "зачека", "залиш", "охорон", "чекай", "wait", "stay", "guard", "stop", "hold")) {
            return isNegated(words, Set.of("стій", "стой", "почека", "зачека", "залиш", "охорон", "чекай", "wait", "stay", "guard", "stop", "hold")) ? Intent.UNKNOWN : Intent.WAIT;
        }
        if (hasAny(words, "йди", "іди", "ходім", "пішли", "пойдем", "супровод", "поверт", "follow", "come", "назад", "сюди", "підход", "підійди")) {
            return isNegated(words, Set.of("йди", "іди", "ходім", "пішли", "пойдем", "супровод", "поверт", "follow", "come", "return", "назад", "сюди", "підход", "підійди")) ? Intent.UNKNOWN : Intent.FOLLOW;
        }
        if (hasAny(words, "дерев", "деревин", "wood", "logs", "tree")
                && hasAny(words, "зрубай", "добуд", "назбир", "збери", "gather", "collect", "get", "chop", "bring", "добудь")) return Intent.GATHER_WOOD;
        if (hasAny(words, "камін", "камень", "stone", "cobble", "deepslate")
                && hasAny(words, "добуд", "назбир", "збери", "gather", "mine", "collect", "get", "bring")) return Intent.GATHER_STONE;
        if (hasAny(words, "заліз", "желез", "iron", "руду")
                && hasAny(words, "добуд", "назбир", "збери", "gather", "mine", "collect", "get", "bring")) return Intent.GATHER_IRON;
        if (hasAny(words, "вугіл", "coal")
                && hasAny(words, "добуд", "назбир", "збери", "gather", "mine", "collect", "get", "bring")) return Intent.GATHER_COAL;
        if (hasAny(words, "побуд", "будуй", "build", "розмісти")
                || hasPhrase(words, "постав", "блок") || hasPhrase(words, "поставити", "блок")
                || hasPhrase(words, "place", "block")) return Intent.BUILD;
        if (hasAny(words, "поїж", "перекуси", "підлікуйся", "eat", "heal")) return Intent.EAT;
        if (hasAny(words, "віддай", "поверни", "скинь", "give", "return")
                && hasAny(words, "ресурс", "предмет", "рюкзак", "інвентар", "items", "resources", "backpack")) return Intent.GIVE;
        if (hasAny(words, "інвентар", "рюкзак", "ресурс", "inventory", "backpack")
                || hasPhrase(words, "що", "маєш") || hasPhrase(words, "what", "do", "you", "have")) return Intent.INVENTORY;
        if (hasAny(words, "дослід", "розвід", "оглян", "погуля", "explor", "scout", "lookaround")) return Intent.EXPLORE;
        if (hasAny(words, "робиш", "займа", "справи", "думаєш", "status")
                || hasPhrase(words, "ти", "де") || hasPhrase(words, "ти", "тут")
                || hasPhrase(words, "where", "are", "you") || hasPhrase(words, "what", "are", "you", "doing")) return Intent.STATUS;
        if (hasAny(words, "привіт", "вітаю", "здоров", "доброго", "hello", "hi", "hey")) return Intent.GREETING;
        return Intent.UNKNOWN;
    }

    public static boolean addressesChatty(String message) {
        for (String word : normalize(message).split(" ")) if (NAMES.contains(word)) return true;
        return false;
    }

    private static boolean hasAny(String[] words, String... prefixes) {
        for (String word : words) for (String prefix : prefixes) if (word.startsWith(prefix)) return true;
        return false;
    }

    private static boolean hasPhrase(String[] words, String... phrase) {
        if (phrase.length > words.length) return false;
        for (int i = 0; i <= words.length - phrase.length; i++) {
            boolean match = true;
            for (int j = 0; j < phrase.length; j++) {
                if (!words[i + j].equals(phrase[j])) { match = false; break; }
            }
            if (match) return true;
        }
        return false;
    }

    private static boolean isNegated(String[] words, Set<String> commandPrefixes) {
        for (int i = 1; i < words.length; i++) {
            if (!NEGATIONS.contains(words[i - 1])) continue;
            for (String prefix : commandPrefixes) if (words[i].startsWith(prefix)) return true;
        }
        return false;
    }

    private static String normalize(String input) {
        if (input == null) return "";
        String value = Normalizer.normalize(input, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replace('’', '\'').replace('`', ' ');
        return value.replaceAll("[^\\p{L}\\p{N}\\s']", " ").trim().replaceAll("\\s+", " ");
    }
}