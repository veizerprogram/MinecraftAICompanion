package com.vitalik.aicompanion;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

/** Flexible offline intent recognition for common Ukrainian and English phrases. */
public final class ChattyIntentParser {
    public enum Intent { FOLLOW, WAIT, EXPLORE, STATUS, GREETING, UNKNOWN }
    private static final Set<String> NAMES = Set.of("chatty", "чатті", "чатти", "чатік", "чатик", "чати");
    private static final Set<String> NEGATIONS = Set.of("не", "ніколи", "don't", "dont", "never");
    private ChattyIntentParser() {}

    public static Intent classify(String message) {
        String[] words = normalize(message).split(" ");
        if (words.length == 0 || (words.length == 1 && words[0].isBlank())) return Intent.UNKNOWN;
        if (hasAny(words, "стій", "стой", "почека", "зачека", "залиш", "охорон", "чекай", "wait", "stay", "guard", "stop", "hold")) {
            return isNegated(words, Set.of("стій", "стой", "почека", "зачека", "залиш", "охорон", "чекай", "wait", "stay", "guard", "stop", "hold")) ? Intent.UNKNOWN : Intent.WAIT;
        }
        if (hasAny(words, "йди", "іди", "ходім", "пішли", "пойдем", "супровод", "поверт", "follow", "come", "return", "назад", "сюди", "підход", "підійди")) {
            return isNegated(words, Set.of("йди", "іди", "ходім", "пішли", "пойдем", "супровод", "поверт", "follow", "come", "return", "назад", "сюди", "підход", "підійди")) ? Intent.UNKNOWN : Intent.FOLLOW;
        }
        if (hasAny(words, "дослід", "розвід", "оглян", "погуля", "explor", "scout", "look")) return Intent.EXPLORE;
        if (hasAny(words, "робиш", "займа", "справи", "думаєш", "де", "тут", "status")) return Intent.STATUS;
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