package me.alfie.immersiveenchanting.gui.tab.book;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Text matching for the {@link Searchbar}. No Minecraft classes, so it can be tested on its own.
 */
final class EnchantmentSearch {

    private EnchantmentSearch() {
    }

    /**
     * Whether an enchantment matches what the player typed.
     *
     * @param query the raw text of the search bar
     * @param name  the enchantment's name in the player's language, e.g. "Fire Aspect"
     * @param id    the enchantment's id, e.g. "minecraft:fire_aspect", so the English id and the mod name also work
     *              when the game is in another language
     */
    static boolean matches(String query, String name, String id) {
        String wanted = normalize(query);
        return wanted.isEmpty() || normalize(name).contains(wanted) || normalize(id).contains(wanted);
    }

    /**
     * Lower case, underscores as spaces, and single spaces only. NFKC turns the full-width letters and spaces that
     * Chinese and Japanese input methods type into normal ones.
     */
    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .replace('_', ' ')
                .replaceAll("\\s+", " ")
                .strip();
    }
}
