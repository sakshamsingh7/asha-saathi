package in.ashasaathi.service;

import java.util.HashMap;
import java.util.Map;

/**
 * Devanagari to Latin, so one lexicon serves three input styles.
 *
 * An ASHA may type "रीमा", say "Rima" into the mic, or write "Reema". Keeping
 * three sets of patterns for the same word is how matching rots. Instead every
 * sentence is romanised first, then matched once.
 *
 * Long vowels collapse to short ones on purpose: सुनीता and Sunita both become
 * "sunita", which is what makes the name list work across scripts.
 */
final class Transliteration {

    private static final Map<Character, String> CONSONANTS = new HashMap<>();
    private static final Map<Character, String> INDEPENDENT_VOWELS = new HashMap<>();
    private static final Map<Character, String> MATRAS = new HashMap<>();
    private static final char HALANT = '\u094D';

    static {
        put(CONSONANTS, "क ख ग घ ङ च छ ज झ ञ ट ठ ड ढ ण त थ द ध न प फ ब भ म य र ल ळ व श ष स ह",
                "k kh g gh n ch chh j jh ny t th d dh n t th d dh n p ph b bh m y r l l v sh sh s h");
        // Nukta letters are stored decomposed (base + U+093C), so they are not
        // mapped here. The nukta is skipped and the base consonant is used:
        // ज़ reads as "ja", which still matches the lexicon.

        put(INDEPENDENT_VOWELS, "अ आ इ ई उ ऊ ऋ ए ऐ ओ औ", "a a i i u u ri e ai o au");

        put(MATRAS, "\u093E \u093F \u0940 \u0941 \u0942 \u0943 \u0947 \u0948 \u094B \u094C",
                "a i i u u ri e ai o au");
    }

    private static void put(Map<Character, String> target, String keys, String values) {
        String[] k = keys.trim().split("\\s+");
        String[] v = values.trim().split("\\s+");
        for (int i = 0; i < k.length && i < v.length; i++) {
            target.put(k[i].charAt(0), v[i]);
        }
    }

    static boolean isDevanagari(char c) {
        return c >= '\u0900' && c <= '\u097F';
    }

    /** Leaves Latin text untouched and converts any Devanagari runs in place. */
    static String romanise(String input) {
        if (input == null || input.isEmpty()) return "";
        StringBuilder out = new StringBuilder(input.length() + 8);

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (!isDevanagari(c)) {
                out.append(c);
                continue;
            }

            if (c >= '\u0966' && c <= '\u096F') {       // Devanagari digits
                out.append((char) ('0' + (c - '\u0966')));
                continue;
            }

            String vowel = INDEPENDENT_VOWELS.get(c);
            if (vowel != null) {
                out.append(vowel);
                char next = i + 1 < input.length() ? input.charAt(i + 1) : 0;
                if (next == '\u0902' || next == '\u0901') {
                    out.append('n');
                    i++;
                } else if (next == '\u0903') {
                    out.append('h');
                    i++;
                }
                continue;
            }

            String consonant = CONSONANTS.get(c);
            if (consonant == null) continue;            // nukta, avagraha, danda
            out.append(consonant);

            char next = i + 1 < input.length() ? input.charAt(i + 1) : 0;
            if (next == HALANT) {
                i++;                                     // dead consonant, no vowel
            } else if (MATRAS.containsKey(next)) {
                out.append(MATRAS.get(next));
                i++;
                // A matra can be followed by anusvara/chandrabindu: मों, हाँ
                char after = i + 1 < input.length() ? input.charAt(i + 1) : 0;
                if (after == '\u0902' || after == '\u0901') {
                    out.append('n');
                    i++;
                } else if (after == '\u0903') {
                    out.append('h');
                    i++;
                }
            } else if (next == '\u0902' || next == '\u0901') {
                out.append("an");                        // implicit 'a' + anusvara: यं -> yan, पं -> pan
                i++;
            } else if (next == '\u0903') {
                out.append("ah");                        // implicit 'a' + visarga
                i++;
            } else {
                out.append('a');                         // implicit vowel
            }
        }
        return out.toString();
    }

    /**
     * Only strip truly glued possessive/honorific suffixes (Marathi "रीमाच्या" -> "rima",
     * English "Priya's" -> "Priya", honorific "Sunitaji" -> "Sunita").
     * Do NOT strip standalone Hindi postpositions ("ka", "ki", "ke", "ko", "ni", "ne", "la", "se")
     * because those are separate words in Hindi and stripping them corrupts real Indian names
     * like Priyanka, Monika, Deepika, Radhika, Shivani, Roshni, Kamla, and Shukla.
     */
    private static final String[] NAME_SUFFIXES = {
            "chyaa", "chya", "cya", "'s", "s'", "ji"
    };

    static String stripNameSuffix(String token) {
        String t = token;
        for (String suffix : NAME_SUFFIXES) {
            if (t.length() - suffix.length() >= 3 && t.endsWith(suffix)) {
                return t.substring(0, t.length() - suffix.length());
            }
        }
        return t;
    }

    private Transliteration() { }
}
