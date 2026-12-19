package com.fa.baiboly.data.litorjia;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Catalogue des gabarits du module Fandaharana :
 * <ul>
 *   <li>Litorjia I à IV : ordre et éléments tirés des deux JSON de synthèse
 *       ({@code litorjia_cas_general.json} et {@code litorjia_cas_rares.json}) ;</li>
 *   <li>Fianakaviana : éléments du mofonaina du jour (remplis à la génération,
 *       vides sinon pour être complétés plus tard).</li>
 * </ul>
 * Les cas rares ne sont jamais ajoutés d'office : ils sont proposés comme
 * suggestions dans l'écran d'ajout d'un élément (voir {@link #rareSuggestions()}).
 */
public final class TemplateCatalog {

    private TemplateCatalog() {}

    public static class TemplateInfo {
        public String id, label, kind;
        public int rank;
        public TemplateInfo(String id, String label, String kind, int rank) {
            this.id = id; this.label = label; this.kind = kind; this.rank = rank;
        }
    }

    /** Suggestion d'élément rare (libellé, type de noeud). */
    public static class Suggestion {
        public final String label;
        public final String type;
        public Suggestion(String label, String type) {
            this.label = label; this.type = type;
        }
    }

    /** Catalogue dans l'ordre d'affichage : Litorjia I à IV puis Fianakaviana. */
    public static List<TemplateInfo> catalog() {
        List<TemplateInfo> list = new ArrayList<>();
        list.add(new TemplateInfo("litorjia-1", "Litorjia I", "litorjia", 1));
        list.add(new TemplateInfo("litorjia-2", "Litorjia II", "litorjia", 2));
        list.add(new TemplateInfo("litorjia-3", "Litorjia III", "litorjia", 3));
        list.add(new TemplateInfo("litorjia-4", "Litorjia IV", "litorjia", 4));
        list.add(new TemplateInfo("fianakaviana", "Fianakaviana", "fianakaviana", 5));
        return list;
    }

    /**
     * Cas rares (présents dans moins de 5 programmes sur 10) : proposés en
     * suggestion, jamais insérés directement dans un gabarit.
     */
    public static List<Suggestion> rareSuggestions() {
        return rareSuggestions(false, false);
    }

    /**
     * Suggestions contextuelles : « Fiarahabana tsingerin'androm-pahasoavana »
     * n'est proposée que dans « Asa vavolombelona » et le premier dimanche
     * du mois.
     */
    public static List<Suggestion> rareSuggestions(boolean inAsaVavolombelona,
                                                   boolean firstSundayOfMonth) {
        List<Suggestion> out = new ArrayList<>();
        out.add(new Suggestion("Famela-keloka", ProgramNode.TYPE_SECTION));
        out.add(new Suggestion("Firaisana latabatra amin'i Tompo", ProgramNode.TYPE_SECTION));
        out.add(new Suggestion("Fanambarana / Vavaka Sitrapon'Andriamanitra", ProgramNode.TYPE_SECTION));
        out.add(new Suggestion("Asan'ny Fiangonana", ProgramNode.TYPE_SECTION));
        out.add(new Suggestion("Fiaiken-keloka", ProgramNode.TYPE_SECTION));
        out.add(new Suggestion("Lavatin'kira", ProgramNode.TYPE_CUSTOM));
        out.add(new Suggestion("Fandatsa / Fanaterana ny valopy", ProgramNode.TYPE_CUSTOM));
        if (inAsaVavolombelona && firstSundayOfMonth) {
            out.add(new Suggestion("Fiarahabana tsingerin'androm-pahasoavana",
                    ProgramNode.TYPE_CUSTOM));
        }
        out.add(new Suggestion("Asa fampaherezana", ProgramNode.TYPE_CUSTOM));
        out.add(new Suggestion("Fampianaram-pinoana", ProgramNode.TYPE_CUSTOM));
        out.add(new Suggestion("Fanamarihana", ProgramNode.TYPE_TEXT));
        out.add(new Suggestion("Fandaharana iombonana", ProgramNode.TYPE_TITLE));
        out.add(new Suggestion("Fiarahabana ny vahiny", ProgramNode.TYPE_CUSTOM));
        out.add(new Suggestion("Fidirana", ProgramNode.TYPE_TITLE));
        out.add(new Suggestion("Hira Tanora", ProgramNode.TYPE_HYMN));
        return out;
    }

    /** Date ISO (yyyy-MM-dd) du jour. */
    public static String todayIso() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d",
                cal.get(java.util.Calendar.YEAR),
                cal.get(java.util.Calendar.MONTH) + 1,
                cal.get(java.util.Calendar.DAY_OF_MONTH));
    }

    /** Vrai si la date ISO est le premier dimanche de son mois. */
    public static boolean isFirstSundayOfMonth(String isoDate) {
        if (isoDate == null || isoDate.trim().isEmpty()) return false;
        try {
            String[] p = isoDate.trim().split("[-/]");
            if (p.length < 3) return false;
            int year = Integer.parseInt(p[0]);
            int month = Integer.parseInt(p[1]);
            int day = Integer.parseInt(p[2]);
            if (month < 1 || month > 12 || day < 1 || day > 31) return false;
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.set(year, month - 1, day, 12, 0, 0);
            cal.set(java.util.Calendar.MILLISECOND, 0);
            return cal.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SUNDAY
                    && day <= 7;
        } catch (Exception e) {
            return false;
        }
    }

    /** Version par défaut du Fanekem-pinoana par gabarit. */
    public static int defaultCreedVersion(String templateId) {
        if (templateId != null && templateId.startsWith("litorjia-")) return 2;
        return 1;
    }

    /** Aperçu des sections de premier niveau d'un gabarit (écran de création). */
    public static String preview(String treeJson) {
        if (treeJson == null) return "";
        StringBuilder sb = new StringBuilder();
        try {
            JSONArray arr = new JSONArray(treeJson);
            int shown = 0;
            for (int i = 0; i < arr.length() && shown < 6; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String type = o.optString("type", "");
                if (ProgramNode.TYPE_SEPARATOR.equals(type)) continue;
                String title = o.optString("title", "").trim();
                if (title.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" · ");
                sb.append(title);
                shown++;
            }
            if (arr.length() > shown) sb.append(" · …");
        } catch (Exception ignored) {}
        return sb.toString();
    }

    // =========================================================
    // Briques
    // =========================================================

    private static JSONObject node(String type, String title, String payload) {
        JSONObject o = new JSONObject();
        try {
            o.put("type", type);
            if (title != null) o.put("title", title);
            if (payload != null && !payload.isEmpty()) o.put("payload", payload);
        } catch (Exception ignored) {}
        return o;
    }

    private static JSONObject node(String type, String title, String payload, JSONArray children) {
        JSONObject o = node(type, title, payload);
        try { if (children != null) o.put("children", children); } catch (Exception ignored) {}
        return o;
    }

    private static JSONArray arr(JSONObject... nodes) {
        JSONArray a = new JSONArray();
        for (JSONObject n : nodes) if (n != null) a.put(n);
        return a;
    }

    private static JSONObject sec(String title, JSONObject... children) {
        return node(ProgramNode.TYPE_SECTION, title, null, arr(children));
    }

    private static JSONObject sep() {
        return node(ProgramNode.TYPE_SEPARATOR, null, null);
    }

    private static JSONObject title(String title) {
        return node(ProgramNode.TYPE_TITLE, title, null);
    }

    private static JSONObject custom(String title) {
        return node(ProgramNode.TYPE_CUSTOM, title, null);
    }

    private static JSONObject hymn(String book, Integer number, int... stanzas) {
        List<Integer> st = new ArrayList<>();
        if (stanzas != null) for (int s : stanzas) st.add(s);
        return node(ProgramNode.TYPE_HYMN, null,
                NodePayloadParser.hymnPayload(book, number, st, null));
    }

    /** Chant présent mais sans numéro : à compléter plus tard. */
    private static JSONObject hymnEmpty() {
        return node(ProgramNode.TYPE_HYMN, null,
                NodePayloadParser.hymnPayload(null, null, null, null));
    }

    /** Lecture biblique à compléter (livre seul, sans chapitre). */
    private static JSONObject bibleToFill(String book) {
        return bibleToFill(book, null);
    }

    /** Lecture biblique à compléter, avec un titre par défaut optionnel. */
    private static JSONObject bibleToFill(String book, String title) {
        List<ProgramNode.BibleRef> refs = new ArrayList<>();
        ProgramNode.BibleRef r = new ProgramNode.BibleRef();
        if (book != null) {
            r.book = book;
            r.bookNumber = com.fa.baiboly.data.parser.BibleRefParser.resolveBookNumber(book);
        }
        refs.add(r);
        return node(ProgramNode.TYPE_BIBLE, title,
                NodePayloadParser.biblePayload(refs));
    }

    private static JSONObject prayer(String kind) {
        return node(ProgramNode.TYPE_PRAYER, null,
                NodePayloadParser.prayerPayload(kind, null));
    }

    private static JSONObject creed(int version) {
        return node(ProgramNode.TYPE_CREED, "Fanekem-pinoana apostolika",
                NodePayloadParser.creedPayload(version));
    }

    private static JSONObject text(String body) {
        return node(ProgramNode.TYPE_TEXT, null, NodePayloadParser.bodyPayload(body));
    }

    private static JSONObject offering() {
        return node(ProgramNode.TYPE_OFFERING, "Rakitra", null);
    }

    /** Titre d'en-tête utilisé tant que le lohahevitra du jour est inconnu. */
    private static final String TITRE_DEFAUT = "Mivavaha mandrakariva";

    private static JSONObject lohahevitraNode(String lohahevitra) {
        String theme = lohahevitra == null ? "" : lohahevitra.trim();
        return node(ProgramNode.TYPE_TITLE,
                theme.isEmpty() ? TITRE_DEFAUT : theme, null);
    }

    /** Remplace le titre du noeud d'en-tête d'un arbre par le lohahevitra. */
    public static String withLohahevitra(String treeJson, String lohahevitra) {
        if (treeJson == null || treeJson.trim().isEmpty()) return treeJson;
        String theme = lohahevitra == null ? "" : lohahevitra.trim();
        if (theme.isEmpty()) return treeJson;
        try {
            JSONArray arr = new JSONArray(treeJson);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null || !ProgramNode.TYPE_TITLE.equals(o.optString("type"))) continue;
                if (o.optString("title", "").isEmpty()) continue;
                o.put("title", theme);
                return arr.toString();
            }
        } catch (Exception ignored) {}
        return treeJson;
    }

    /** Section des lectures remplies automatiquement (rôle readings). */
    static JSONObject readingsSection() {
        return node(ProgramNode.TYPE_SECTION, "Vakiteny",
                rolePayload(ProgramNode.ROLE_READINGS), new JSONArray());
    }

    static String rolePayload(String role) { return NodePayloadParser.rolePayload(role); }

    // =========================================================
    // Arbres des gabarits
    // =========================================================

    public static String tree(String templateId) {
        return tree(templateId, null);
    }

    public static String tree(String templateId, String lohahevitra) {
        switch (safe(templateId)) {
            case "litorjia-1":
                // Ordre Litorjia I (cas_general.json)
                return arr(
                        lohahevitraNode(lohahevitra),
                        sep(),
                        sec("Fiderana", bibleToFill("Salamo", "Fitarihana"), hymnEmpty(),
                                prayer("fiderana")),
                        sec("Fanambarana / Vavaka Sitrapon'Andriamanitra",
                                bibleToFill(null), hymnEmpty()),
                        sec("Fiaiken-keloka", hymnEmpty()),
                        sec("Famelan-keloka", hymnEmpty()),
                        sec("Fanekem-pinoana", creed(2)),
                        sec("Raharaham-piangonana", custom("Raharahan'ny Fiangonana")),
                        sec("Rakitra", offering()),
                        sec("Fanolorana ny rakitra", hymnEmpty()),
                        sec("Fankalazana ny Tenin'Andriamanitra",
                                readingsSection(), hymnEmpty(), prayer("fangatahana"),
                                title("Toriteny")),
                        sec("Asa vavolombelona", custom("Harona mamangy")),
                        sec("Famarana", hymnEmpty()),
                        title("Tsodrano"),
                        title("Soli Deo Gloria")
                ).toString();
            case "litorjia-2":
                // Ordre Litorjia II (cas_general.json)
                return arr(
                        lohahevitraNode(lohahevitra),
                        sep(),
                        sec("Fiarabana apostolika", bibleToFill("Salamo", "Fitarihana"), hymnEmpty()),
                        sec("Fiderana", bibleToFill("Salamo"), hymnEmpty(),
                                prayer("fiderana")),
                        sec("Tenin'Andriamanitra / Fanambarana ny Tenin'Andriamanitra",
                                readingsSection(), hymnEmpty(), title("Toriteny"),
                                prayer("fangatahana"), creed(2)),
                        sec("Asan'ny Fiangonana / Asan'Andriamanitra",
                                custom("Raharahan'ny Fiangonana"), offering(),
                                hymnEmpty(), custom("Fanolorana ny rakitra")),
                        sec("Asa vavolombelona", custom("Harona mamangy")),
                        sec("Famarana", hymnEmpty()),
                        title("Tsodrano"),
                        title("Soli Deo Gloria")
                ).toString();
            case "litorjia-3":
                // Ordre Litorjia III (cas_general.json)
                return arr(
                        lohahevitraNode(lohahevitra),
                        sep(),
                        sec("Fiarahabana sy Fiderana", bibleToFill("Salamo", "Fitarihana"),
                                hymnEmpty(), prayer("fiderana")),
                        sec("Fanambarana ny Tenin'Andriamanitra",
                                readingsSection(), hymnEmpty(), title("Toriteny"),
                                prayer("fangatahana")),
                        sec("Famelan-keloka", hymnEmpty(), creed(2)),
                        sec("Rakitra", offering(), custom("Fanolorana ny rakitra"),
                                hymnEmpty()),
                        sec("Raharaham-piangonana", custom("Asa vavolombelona"),
                                custom("Harona mamangy")),
                        sec("Famarana", hymnEmpty()),
                        title("Tsodrano"),
                        title("Soli Deo Gloria")
                ).toString();
            case "litorjia-4":
                // Ordre Litorjia IV (cas_general.json)
                return arr(
                        lohahevitraNode(lohahevitra),
                        sep(),
                        sec("Fiarabana apostolika"),
                        sec("Fiderana", hymnEmpty()),
                        sec("Raharaham-piangonana", bibleToFill("Salamo", "Fitarihana")),
                        sec("Fanambarana ny Tenin'Andriamanitra",
                                readingsSection(), hymnEmpty(), title("Toriteny"),
                                prayer("fangatahana"), custom("Fampianaram-pinoana")),
                        creed(2),
                        sec("Asa vavolombelona", custom("Harona mamangy")),
                        sec("Rakitra", offering()),
                        sec("Fanolorana ny rakitra", hymnEmpty()),
                        sec("Famarana", hymnEmpty()),
                        title("Tsodrano"),
                        title("Soli Deo Gloria")
                ).toString();
            case "fianakaviana":
                // Éléments du mofonaina du jour ; vides si le contenu manque.
                // Ordre : Fitarihana (1re lecture), Hira, Vavaka,
                // Vakiteny (verset du jour), Vavaka, Hira, Famaranana.
                return arr(
                        node(ProgramNode.TYPE_TITLE, "Mofonaina", null),
                        node(ProgramNode.TYPE_BIBLE, "Fitarihana",
                                NodePayloadParser.biblePayload(new ArrayList<>())),
                        node(ProgramNode.TYPE_HYMN, "Hira",
                                NodePayloadParser.hymnPayload(null, null, null, null)),
                        node(ProgramNode.TYPE_PRAYER, "Vavaka",
                                NodePayloadParser.prayerPayload(null, null)),
                        node(ProgramNode.TYPE_BIBLE, "Vakiteny",
                                NodePayloadParser.biblePayload(new ArrayList<>())),
                        node(ProgramNode.TYPE_PRAYER, "Vavaka",
                                NodePayloadParser.prayerPayload(null, null)),
                        node(ProgramNode.TYPE_HYMN, "Hira",
                                NodePayloadParser.hymnPayload(null, null, null, null)),
                        title("Famaranana")
                ).toString();
            default:
                return null;
        }
    }


    // =========================================================
    // Seed en base (idempotent)
    // =========================================================

    public static void seed(android.database.sqlite.SQLiteDatabase db) {
        seed(db, null);
    }

    public static void seed(android.database.sqlite.SQLiteDatabase db, String lohahevitra) {
        try {
            db.execSQL("BEGIN IMMEDIATE");
            // Les anciens gabarits « niveaux » n'existent plus.
            db.execSQL("DELETE FROM program_template WHERE id IN "
                    + "('level-1','level-2','level-3','level-4','level-5')");
            for (TemplateInfo t : catalog()) {
                android.database.Cursor c = db.rawQuery(
                        "SELECT id FROM program_template WHERE id=?", new String[]{t.id});
                boolean exists = c.moveToFirst();
                if (c != null) c.close();
                String tree = tree(t.id, lohahevitra);
                if (tree == null) continue;
                if (exists) {
                    android.content.ContentValues upd = new android.content.ContentValues();
                    upd.put("tree", tree);
                    upd.put("label", t.label);
                    upd.put("kind", t.kind);
                    upd.put("rank", t.rank);
                    db.update("program_template", upd, "id=?", new String[]{t.id});
                    continue;
                }
                android.content.ContentValues cv = new android.content.ContentValues();
                cv.put("id", t.id);
                cv.put("label", t.label);
                cv.put("kind", t.kind);
                cv.put("rank", t.rank);
                cv.put("tree", tree);
                db.insertWithOnConflict("program_template", null, cv,
                        android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE);
            }
            db.execSQL("COMMIT");
        } catch (Exception e) {
            try { db.execSQL("ROLLBACK"); } catch (Exception ignored) {}
        }
    }

    private static String safe(String s) { return s == null ? "" : s; }
}
