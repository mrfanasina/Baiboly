package com.fa.baiboly.data.dictionary;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.fa.baiboly.data.DatabaseHelper;
import com.fa.baiboly.models.DictionaryEntry;
import com.fa.baiboly.models.DictionaryLink;
import com.fa.baiboly.models.DictionaryOccurrence;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Accès au dictionnaire biblique stocké dans baiboly_mg.db
 * (tables bible_dictionary, dictionary_links, dictionary_aliases,
 * annotation_dictionary).
 *
 * Une seule instance par processus : le cache des liens par verset évite de
 * relire la base à chaque re-rendu d'une page du lecteur.
 */
public final class DictionaryService {

    private static final String SELECT_ENTRY =
            "SELECT id, headword, headword_norm, qualifier, definition " +
                    "FROM bible_dictionary ";

    private static volatile DictionaryService instance;

    private final DatabaseHelper dbHelper;

    private Integer entryCount;

    /**
     * Index mot normalisé -> identifiant de fiche, pour souligner dans une
     * définition tous les mots qui ont leur propre entrée. Construit une fois
     * par processus (3 000 entrées, plus les alias).
     */
    private volatile Map<String, Integer> wordIndex;

    /** Fragments de vedette qui ne doivent jamais devenir des liens. */
    private static final Set<String> INDEX_STOPWORDS = new HashSet<>(Arrays.asList(
            "ny", "sy", "na", "ary", "dia", "no", "fa", "ka", "ho", "i", "ilay",
            "amin", "an", "ao", "eto", "izay", "koa", "vetivety"));

    /**
     * Vedettes dont la casse est significative.
     *
     * <p>« toy » est un mot malgache courant (« comme », « ainsi ») répété des
     * centaines de fois dans le texte biblique. « Toy » (et « TOY ») désigne au
     * contraire le nom propre du roi de Hamath (II Sam 8:9-10). Pour ces
     * vedettes, seules les formes listées ici, comparées avec la casse exacte,
     * sont acceptées comme liens.</p>
     */
    private static final Map<String, Set<String>> EXACT_CASE_FORMS;

    /**
     * Mots qui suivent le démonstratif courant « toy » (toy ny, toy izany,
     * toy izay, toy izao...). Leur présence après « Toy » prouve qu'il s'agit
     * du mot courant et non du nom propre du roi de Hamata.
     */
    private static final Set<String> TOY_DEMONSTRATIVE_FOLLOWERS =
            Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
                    "ny", "izany", "izay", "izao", "ity", "itony", "iny")));

    static {
        Map<String, Set<String>> forms = new HashMap<>();
        forms.put("toy", Collections.unmodifiableSet(
                new HashSet<>(Arrays.asList("Toy", "TOY"))));
        EXACT_CASE_FORMS = Collections.unmodifiableMap(forms);
    }

    /**
     * Cache borné des liens d'un verset (accès le plus récent en dernier).
     * 4096 versets couvrent largement plusieurs livres sans gonfler la mémoire.
     */
    private final LinkedHashMap<Integer, List<DictionaryLink>> verseCache =
            new LinkedHashMap<Integer, List<DictionaryLink>>(512, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(
                        Map.Entry<Integer, List<DictionaryLink>> eldest) {
                    return size() > 4096;
                }
            };

    private DictionaryService(Context context) {
        this.dbHelper = new DatabaseHelper(context.getApplicationContext());
    }

    public static DictionaryService get(Context context) {
        if (instance == null) {
            synchronized (DictionaryService.class) {
                if (instance == null) {
                    instance = new DictionaryService(context);
                }
            }
        }
        return instance;
    }

    // =====================================================
    // RECHERCHE / LECTURE DES ENTRÉES
    // =====================================================

    /** Toutes les entrées, triées par ordre alphabétique. */
    public List<DictionaryEntry> getAll() {
        List<DictionaryEntry> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery(SELECT_ENTRY + "ORDER BY headword_norm COLLATE NOCASE", null);
        readEntries(c, list);
        return list;
    }

    /**
     * Recherche par mot (forme normalisée ou affichée), les correspondances
     * exactes puis les préfixes d'abord.
     */
    public List<DictionaryEntry> search(String query, int limit) {
        List<DictionaryEntry> list = new ArrayList<>();
        String q = normalize(query);
        if (q.isEmpty()) {
            return list;
        }

        String escaped = escapeLike(q);
        String contains = "%" + escaped + "%";
        String prefix = escaped + "%";

        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery(
                SELECT_ENTRY +
                        "WHERE headword_norm LIKE ? ESCAPE '\\' " +
                        "OR LOWER(headword) LIKE ? ESCAPE '\\' " +
                        "ORDER BY CASE " +
                        "WHEN headword_norm = ? THEN 0 " +
                        "WHEN headword_norm LIKE ? ESCAPE '\\' THEN 1 " +
                        "ELSE 2 END, headword_norm COLLATE NOCASE " +
                        "LIMIT ?",
                new String[]{contains, contains, q, prefix, String.valueOf(limit)});
        readEntries(c, list);
        return list;
    }

    public DictionaryEntry getById(int id) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery(SELECT_ENTRY + "WHERE id = ?",
                new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) {
                return entryFrom(c);
            }
            return null;
        } finally {
            c.close();
        }
    }

    /**
     * Toutes les fiches dans l'ordre alphabétique de la liste, réduites à leur
     * identifiant et leur vedette (la définition est {@code null}).
     *
     * <p>Sert au pager des fiches : l'ordre complet est connu d'avance, mais
     * chaque définition n'est lue qu'à l'affichage de sa page.</p>
     */
    public List<DictionaryEntry> getAllHeadwords() {
        List<DictionaryEntry> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT id, headword, headword_norm, qualifier " +
                        "FROM bible_dictionary " +
                        "ORDER BY headword_norm COLLATE NOCASE, id", null);
        try {
            while (c.moveToNext()) {
                list.add(new DictionaryEntry(
                        c.getInt(0),
                        c.getString(1),
                        c.getString(2),
                        c.isNull(3) ? null : c.getString(3),
                        null));
            }
        } finally {
            c.close();
        }
        return list;
    }

    /**
     * Identifiant de la fiche correspondant exactement à un mot (en-tête ou
     * alias), ou {@code null}. Sert aux renvois « Jereo Andriamanitra » des
     * définitions.
     */
    public Integer findIdByHeadword(String raw) {
        String norm = normalize(raw);
        if (norm.isEmpty()) {
            return null;
        }

        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT id FROM bible_dictionary WHERE headword_norm = ? LIMIT 1",
                new String[]{norm});
        try {
            if (c.moveToFirst()) {
                return c.getInt(0);
            }
        } finally {
            c.close();
        }

        c = db.rawQuery(
                "SELECT dict_id FROM dictionary_aliases WHERE alias_norm = ? LIMIT 1",
                new String[]{norm});
        try {
            if (c.moveToFirst()) {
                return c.getInt(0);
            }
        } finally {
            c.close();
        }

        // Repli pour les en-têtes qualifiés : « Eloy » doit retrouver
        // « ELOY (Andriamanitra). ». On ne lie que si une seule fiche
        // correspond, sinon « Heroda » (plusieurs fiches) resterait ambigu.
        String escaped = escapeLike(norm);
        c = db.rawQuery(
                "SELECT id FROM bible_dictionary " +
                        "WHERE headword_norm LIKE ? ESCAPE '\\' " +
                        "OR headword_norm LIKE ? ESCAPE '\\' " +
                        "GROUP BY id LIMIT 2",
                new String[]{escaped + " %", escaped + " (%"});
        try {
            if (c.moveToFirst()) {
                int id = c.getInt(0);
                if (!c.moveToNext()) {
                    return id;
                }
            }
        } finally {
            c.close();
        }
        return null;
    }

    /**
     * Mot du jour : un tirage stable pour la date courante, décalé par
     * {@code offset} quand l'utilisateur demande un autre mot.
     */
    public DictionaryEntry getDailyWord(int offset) {
        int total = count();
        if (total <= 0) {
            return null;
        }

        Calendar calendar = Calendar.getInstance();
        long day = calendar.get(Calendar.YEAR) * 1000L
                + calendar.get(Calendar.DAY_OF_YEAR);
        long seed = day * 31L + offset * 7919L;
        int index = Math.floorMod(new Random(seed).nextInt(), total);

        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery(
                SELECT_ENTRY + "ORDER BY id LIMIT 1 OFFSET ?",
                new String[]{String.valueOf(index)});
        try {
            if (c.moveToFirst()) {
                return entryFrom(c);
            }
            return null;
        } finally {
            c.close();
        }
    }

    /**
     * Index de tous les mots du dictionnaire (vedettes et alias), normalisés
     * comme {@link #normalize(String)}, vers leur fiche. C'est ce qui permet
     * de souligner les renvois internes d'une définition.
     */
    public Map<String, Integer> getWordIndex() {
        Map<String, Integer> index = wordIndex;
        if (index != null) {
            return index;
        }

        synchronized (this) {
            if (wordIndex != null) {
                return wordIndex;
            }

            Map<String, Integer> built = new HashMap<>();
            SQLiteDatabase db = dbHelper.getReadableDatabase();

            Cursor c = db.rawQuery(
                    "SELECT id, headword FROM bible_dictionary", null);
            try {
                while (c.moveToNext()) {
                    addHeadwordKeys(built, c.getString(1), c.getInt(0));
                }
            } finally {
                c.close();
            }

            c = db.rawQuery(
                    "SELECT dict_id, alias FROM dictionary_aliases", null);
            try {
                while (c.moveToNext()) {
                    addIndexKey(built, c.getString(1), c.getInt(0));
                }
            } finally {
                c.close();
            }

            wordIndex = built;
            return built;
        }
    }

    /**
     * Indique si un mot trouvé dans un texte peut être lié à la vedette
     * {@code headwordNorm}. Les vedettes absentes de {@link #EXACT_CASE_FORMS}
     * restent insensibles à la casse ; pour les autres, la comparaison est
     * stricte (« Toy » ou « TOY », mais jamais « toy »).
     */
    public static boolean isDictionaryFormAccepted(String headwordNorm, String word) {
        if (headwordNorm == null) {
            return true;
        }
        Set<String> exactForms = EXACT_CASE_FORMS.get(headwordNorm);
        if (exactForms == null) {
            return true;
        }
        return word != null && exactForms.contains(word);
    }

    /**
     * Variante contextuelle de {@link #isDictionaryFormAccepted(String, String)}.
     *
     * <p>Pour « Toy », la seule casse ne suffit pas : le texte biblique écrit
     * « Toy ny... », « Toy izany... » en début de phrase avec une majuscule,
     * alors qu'il s'agit du mot courant. Le nom propre n'apparaît que dans
     * II Sam. 8:9-10 et I Tan. 18:9-10. On rejette donc la forme lorsque le
     * mot est suivi d'un des démonstratifs de {@link #TOY_DEMONSTRATIVE_FOLLOWERS}.
     * Les autres vedettes restent insensibles au contexte.</p>
     *
     * @param text  texte complet dans lequel le mot a été trouvé (peut être null)
     * @param start position du mot dans {@code text}
     */
    public static boolean isDictionaryFormAccepted(String headwordNorm, String word,
                                                   CharSequence text, int start) {
        if (!isDictionaryFormAccepted(headwordNorm, word)) {
            return false;
        }
        if (headwordNorm == null || text == null
                || !EXACT_CASE_FORMS.containsKey(headwordNorm)) {
            return true;
        }
        // « TOY » en capitales désigne toujours le nom propre (sigle, vedette).
        if ("TOY".equals(word)) {
            return true;
        }
        String next = nextWord(text, start + word.length());
        return next == null || !TOY_DEMONSTRATIVE_FOLLOWERS.contains(next);
    }

    /**
     * Mot suivant {@code from} dans un texte, en minuscules, ou {@code null}.
     * Les espaces et la ponctuation sont ignorés : « Toy, mpanjakan'i »
     * renvoie « mpanjakan'i ».
     */
    private static String nextWord(CharSequence text, int from) {
        int index = Math.max(0, from);
        while (index < text.length() && !Character.isLetter(text.charAt(index))) {
            index++;
        }
        int start = index;
        while (index < text.length()) {
            char c = text.charAt(index);
            if (!Character.isLetter(c) && c != '\'' && c != '\u2019') {
                break;
            }
            index++;
        }
        if (index <= start) {
            return null;
        }
        return text.subSequence(start, index).toString().toLowerCase(Locale.ROOT);
    }

    /**
     * Clause SQL {@code AND <colonne> IN (...)} limitant une vedette à ses
     * formes exactes, ou chaîne vide si la casse n'a pas d'importance. Les
     * valeurs sont ajoutées à {@code args} dans l'ordre des paramètres.
     */
    private static String exactCaseClause(String headwordNorm, String column,
                                          List<String> args) {
        Set<String> forms = EXACT_CASE_FORMS.get(headwordNorm);
        if (forms == null) {
            return "";
        }

        StringBuilder clause = new StringBuilder(" AND ").append(column).append(" IN (");
        int index = 0;
        for (String form : forms) {
            if (index++ > 0) {
                clause.append(", ");
            }
            clause.append('?');
            args.add(form);
        }
        return clause.append(')').toString();
    }

    /** Forme normalisée de la vedette d'une fiche, ou {@code null}. */
    private String headwordNormOf(int dictId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT headword_norm FROM bible_dictionary WHERE id = ? LIMIT 1",
                new String[]{String.valueOf(dictId)});
        try {
            return c.moveToFirst() ? c.getString(0) : null;
        } finally {
            c.close();
        }
    }

    /**
     * Une vedette peut contenir une précision entre parenthèses et plusieurs
     * formes séparées par « , », « na » ou « sy » : chacune devient un lien.
     */
    private static void addHeadwordKeys(Map<String, Integer> index,
                                        String headword, int id) {
        if (headword == null) {
            return;
        }

        int paren = headword.indexOf('(');
        String base = paren > 0 ? headword.substring(0, paren) : headword;

        for (String alternative : base.split("\\s*,\\s*")) {
            // « , na ADORAMA » : le séparateur virgule laisse le « na » en tête.
            String cleaned = alternative.replaceFirst("(?i)^(?:na|sy)\\s+", "");
            for (String part : cleaned.split("(?i)\\s+(?:na|sy)\\s+")) {
                addIndexKey(index, part, id);
            }
        }
    }

    private static void addIndexKey(Map<String, Integer> index,
                                    String raw, int id) {
        String key = normalize(raw);

        while (!key.isEmpty()
                && ".,;:!?\"".indexOf(key.charAt(key.length() - 1)) >= 0) {
            key = key.substring(0, key.length() - 1).trim();
        }

        if (key.length() < 3 || INDEX_STOPWORDS.contains(key)) {
            return;
        }
        // N'accepte que de vrais mots (lettres, apostrophes, traits d'union,
        // espaces) : pas de « No.6 » ni de référence biblique.
        if (!key.matches("[\\p{L}'’\\- ]+")) {
            return;
        }

        if (!index.containsKey(key)) {
            index.put(key, id);
        }
    }

    /**
     * Tous les versets où l'entrée apparaît, sans plafond d'affichage.
     */
    public List<DictionaryOccurrence> getAllOccurrences(int dictId) {
        return getOccurrences(dictId, Integer.MAX_VALUE);
    }

    public synchronized int count() {
        if (entryCount != null) {
            return entryCount;
        }
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM bible_dictionary", null);
        try {
            entryCount = c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
        return entryCount;
    }

    // =====================================================
    // LIENS MOT <-> VERSETS
    // =====================================================

    /** Occurrences du mot dans un verset (positions prêtes pour le rendu). */
    public synchronized List<DictionaryLink> getLinksForVerse(int verseId) {
        List<DictionaryLink> cached = verseCache.get(verseId);
        if (cached != null) {
            return cached;
        }

        List<DictionaryLink> links = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT l.dict_id, l.verse_id, l.book_number, l.chapter, l.verse, " +
                        "l.start_position, l.end_position, l.word, d.headword_norm, v.text " +
                        "FROM dictionary_links l " +
                        "JOIN bible_dictionary d ON d.id = l.dict_id " +
                        "LEFT JOIN bible_verses v ON v.id = l.verse_id " +
                        "WHERE l.verse_id = ? " +
                        "ORDER BY l.start_position",
                new String[]{String.valueOf(verseId)});
        try {
            while (c.moveToNext()) {
                String word = c.getString(7);
                // « Toy ny... » reste le mot courant : seul le vrai nom propre
                // (Toy / TOY) est souligné et cliquable dans le lecteur.
                if (!isDictionaryFormAccepted(c.getString(8), word,
                        c.isNull(9) ? null : c.getString(9), c.getInt(5))) {
                    continue;
                }
                links.add(new DictionaryLink(
                        c.getInt(0), c.getInt(1), c.getInt(2), c.getInt(3),
                        c.getInt(4), c.getInt(5), c.getInt(6), word));
            }
        } finally {
            c.close();
        }

        verseCache.put(verseId, links);
        return links;
    }

    /** Versets où l'entrée apparaît (dédoublonnés), dans l'ordre canonique. */
    public List<DictionaryOccurrence> getOccurrences(int dictId, int limit) {
        List<DictionaryOccurrence> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();

        String headwordNorm = headwordNormOf(dictId);
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(dictId));
        String exactCase = exactCaseClause(headwordNorm, "l.word", args);

        // Vedettes à casse significative (« Toy ») : le contexte du verset
        // décide, il faut donc lire chaque occurrence avant de la garder.
        if (EXACT_CASE_FORMS.containsKey(headwordNorm)) {
            return getContextualOccurrences(dictId, headwordNorm, exactCase, args, limit);
        }

        args.add(String.valueOf(limit));

        Cursor c = db.rawQuery(
                "SELECT l.book_number, b.mg, l.chapter, l.verse " +
                        "FROM dictionary_links l " +
                        "JOIN bible_books b ON b.numero = l.book_number " +
                        "WHERE l.dict_id = ?" + exactCase + " " +
                        "GROUP BY l.book_number, l.chapter, l.verse " +
                        "ORDER BY l.book_number, l.chapter, l.verse " +
                        "LIMIT ?",
                args.toArray(new String[0]));
        try {
            while (c.moveToNext()) {
                list.add(new DictionaryOccurrence(
                        c.getInt(0), c.getString(1), c.getInt(2), c.getInt(3)));
            }
        } finally {
            c.close();
        }
        return list;
    }

    /** Nombre total de versets où l'entrée apparaît. */
    public int countOccurrences(int dictId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();

        String headwordNorm = headwordNormOf(dictId);
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(dictId));
        String exactCase = exactCaseClause(headwordNorm, "l.word", args);

        if (EXACT_CASE_FORMS.containsKey(headwordNorm)) {
            return countContextualOccurrences(headwordNorm, exactCase, args);
        }

        Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM (" +
                        "SELECT 1 FROM dictionary_links " +
                        "WHERE dict_id = ?" + exactCase + " " +
                        "GROUP BY book_number, chapter, verse)",
                args.toArray(new String[0]));
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    /**
     * Occurrences d'une vedette à casse significative, filtrées par le
     * contexte de chaque verset puis dédoublonnées par verset.
     */
    private List<DictionaryOccurrence> getContextualOccurrences(
            int dictId, String headwordNorm, String exactCase,
            List<String> args, int limit) {
        List<DictionaryOccurrence> list = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT l.book_number, b.mg, l.chapter, l.verse, l.word, " +
                        "l.start_position, v.text " +
                        "FROM dictionary_links l " +
                        "JOIN bible_books b ON b.numero = l.book_number " +
                        "LEFT JOIN bible_verses v ON v.id = l.verse_id " +
                        "WHERE l.dict_id = ?" + exactCase + " " +
                        "ORDER BY l.book_number, l.chapter, l.verse, l.start_position",
                args.toArray(new String[0]));
        try {
            while (c.moveToNext()) {
                String word = c.getString(4);
                String text = c.isNull(6) ? null : c.getString(6);
                if (!isDictionaryFormAccepted(headwordNorm, word, text, c.getInt(5))) {
                    continue;
                }
                String key = c.getInt(0) + ":" + c.getInt(2) + ":" + c.getInt(3);
                if (!seen.add(key)) {
                    continue;
                }
                list.add(new DictionaryOccurrence(
                        c.getInt(0), c.getString(1), c.getInt(2), c.getInt(3)));
                if (list.size() >= limit) {
                    break;
                }
            }
        } finally {
            c.close();
        }
        return list;
    }

    /** Nombre de versets retenus pour une vedette à casse significative. */
    private int countContextualOccurrences(String headwordNorm, String exactCase,
                                           List<String> args) {
        Set<String> seen = new HashSet<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT l.book_number, l.chapter, l.verse, l.word, " +
                        "l.start_position, v.text " +
                        "FROM dictionary_links l " +
                        "LEFT JOIN bible_verses v ON v.id = l.verse_id " +
                        "WHERE l.dict_id = ?" + exactCase + " " +
                        "ORDER BY l.book_number, l.chapter, l.verse, l.start_position",
                args.toArray(new String[0]));
        try {
            while (c.moveToNext()) {
                String word = c.getString(3);
                String text = c.isNull(5) ? null : c.getString(5);
                if (!isDictionaryFormAccepted(headwordNorm, word, text, c.getInt(4))) {
                    continue;
                }
                seen.add(c.getInt(0) + ":" + c.getInt(1) + ":" + c.getInt(2));
            }
        } finally {
            c.close();
        }
        return seen.size();
    }

    // =====================================================
    // OUTILS
    // =====================================================

    private static void readEntries(Cursor c, List<DictionaryEntry> out) {
        if (c == null) return;
        try {
            while (c.moveToNext()) {
                out.add(entryFrom(c));
            }
        } finally {
            c.close();
        }
    }

    private static DictionaryEntry entryFrom(Cursor c) {
        return new DictionaryEntry(
                c.getInt(0),
                c.getString(1),
                c.getString(2),
                c.isNull(3) ? null : c.getString(3),
                c.getString(4));
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return value.trim().toLowerCase()
                .replace('\u2019', '\'')
                .replaceAll("\\s+", " ");
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
