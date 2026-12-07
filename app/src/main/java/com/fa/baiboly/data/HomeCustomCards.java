package com.fa.baiboly.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Cartes personnalisées de l'accueil : ajoutées depuis les paramètres
 * (filaharana mofonaina) et affichées avec les autres cartes.
 *
 * <p>Quatre types : un andininy, un hira, un fanekena ou une note libre.
 * Le contenu d'une carte « andininy / hira / fanekena » est sa référence,
 * le contenu d'une note est son texte. Tout est enregistré en JSON dans
 * les préférences de l'application : aucune nouvelle base n'est créée.</p>
 */
public final class HomeCustomCards {

    public static final String PREFS_NAME = "app_settings";
    public static final String KEY_CARDS = "home_custom_cards";
    /** Cartes de l'accueil masquées par l'utilisateur (ids séparés par virgule). */
    public static final String KEY_HIDDEN = "home_hidden_cards";

    public static final String TYPE_VERSE = "verse";
    public static final String TYPE_SONG = "song";
    public static final String TYPE_FANEKENA = "fanekena";
    public static final String TYPE_NOTE = "note";

    /** Préfixe d'identifiant : impossible de confondre avec une carte intégrée. */
    public static final String ID_PREFIX = "custom_";

    private HomeCustomCards() {
    }

    /** Une carte personnalisée de l'accueil. */
    public static final class Card {
        public final String id;
        public final String type;
        public final String title;
        public final String content;

        public Card(String id, String type, String title, String content) {
            this.id = id;
            this.type = type;
            this.title = title != null ? title : "";
            this.content = content != null ? content : "";
        }

        public boolean isNote() {
            return TYPE_NOTE.equals(type);
        }

        /** Étiquette courte du type, affichée en haut de la carte. */
        public String typeLabel() {
            switch (type) {
                case TYPE_VERSE: return "ANDININY";
                case TYPE_SONG: return "HIRA";
                case TYPE_FANEKENA: return "FANEKENA";
                case TYPE_NOTE: return "NAOTY";
                default: return "";
            }
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Toutes les cartes personnalisées, dans leur ordre de création. */
    public static List<Card> getAll(Context context) {
        List<Card> cards = new ArrayList<>();
        String raw = prefs(context).getString(KEY_CARDS, null);
        if (raw == null || raw.isEmpty()) return cards;
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject json = array.optJSONObject(i);
                if (json == null) continue;
                String id = json.optString("id", "");
                String type = json.optString("type", TYPE_NOTE);
                if (id.isEmpty()) continue;
                cards.add(new Card(id, type,
                        json.optString("title", ""),
                        json.optString("content", "")));
            }
        } catch (Exception ignored) {
            // JSON illisible : on repart d'une liste vide plutôt que de planter.
        }
        return cards;
    }

    public static Card get(Context context, String id) {
        if (id == null) return null;
        for (Card card : getAll(context)) {
            if (id.equals(card.id)) return card;
        }
        return null;
    }

    /** Ajoute une carte et renvoie sa version enregistrée. */
    public static Card add(Context context, String type, String title, String content) {
        Card card = new Card(ID_PREFIX + UUID.randomUUID().toString().replace("-", ""),
                type, title, content);
        List<Card> cards = getAll(context);
        cards.add(card);
        save(context, cards);
        return card;
    }

    public static void remove(Context context, String id) {
        List<Card> cards = getAll(context);
        for (int i = cards.size() - 1; i >= 0; i--) {
            if (cards.get(i).id.equals(id)) cards.remove(i);
        }
        save(context, cards);
    }

    private static void save(Context context, List<Card> cards) {
        JSONArray array = new JSONArray();
        for (Card card : cards) {
            try {
                JSONObject json = new JSONObject();
                json.put("id", card.id);
                json.put("type", card.type);
                json.put("title", card.title);
                json.put("content", card.content);
                array.put(json);
            } catch (Exception ignored) {
                // Champ texte uniquement : l'échec est théorique.
            }
        }
        prefs(context).edit().putString(KEY_CARDS, array.toString()).apply();
    }

    /** Cartes de l'accueil que l'utilisateur ne veut plus voir. */
    public static Set<String> getHidden(Context context) {
        String raw = prefs(context).getString(KEY_HIDDEN, "");
        Set<String> hidden = new HashSet<>();
        if (raw == null || raw.isEmpty()) return hidden;
        for (String part : raw.split(",")) {
            String id = part.trim();
            if (!id.isEmpty()) hidden.add(id);
        }
        return hidden;
    }

    public static void setHidden(Context context, Set<String> hidden) {
        StringBuilder sb = new StringBuilder();
        if (hidden != null) {
            for (String id : hidden) {
                if (sb.length() > 0) sb.append(',');
                sb.append(id);
            }
        }
        prefs(context).edit().putString(KEY_HIDDEN, sb.toString()).apply();
    }

    public static boolean isHidden(Context context, String id) {
        return getHidden(context).contains(id);
    }

    /** Toutes les cartes personnalisées sont des cartes à masquer possible. */
    public static List<String> ids(Context context) {
        List<String> ids = new ArrayList<>();
        for (Card card : getAll(context)) ids.add(card.id);
        return ids;
    }

    /** Libellés proposés pour le choix du type d'une nouvelle carte. */
    public static List<String> typeLabels() {
        return new ArrayList<>(Arrays.asList(
                "Andininy (Baiboly)", "Hira", "Fanekena", "Naoty / eritreritra"));
    }

    public static String typeAt(int index) {
        switch (index) {
            case 0: return TYPE_VERSE;
            case 1: return TYPE_SONG;
            case 2: return TYPE_FANEKENA;
            default: return TYPE_NOTE;
        }
    }
}
