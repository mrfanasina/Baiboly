package com.fa.baiboly.ui.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.fa.baiboly.SettingsFragment;
import com.fa.baiboly.data.AinaMofonainaRepository;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.MofonainaRepository;
import com.fa.baiboly.data.bible.BibleService;
import com.fa.baiboly.data.dictionary.DictionaryService;
import com.fa.baiboly.data.history.HistoryService;
import com.fa.baiboly.data.marks.MarkService;
import com.fa.baiboly.data.perikopa.PerikopaService;
import com.fa.baiboly.data.reading.ReadingService;
import com.fa.baiboly.models.Book;
import com.fa.baiboly.models.DictionaryEntry;
import com.fa.baiboly.models.History;
import com.fa.baiboly.models.MofonainaData;
import com.fa.baiboly.models.MofonainaDay;
import com.fa.baiboly.models.PerikopaDay;
import com.fa.baiboly.models.Reading;
import com.fa.baiboly.models.Verse;
import com.fa.baiboly.models.VerseMark;
import com.fa.baiboly.ui.favorites.FavoritesActivity;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Dernières données affichées par l'accueil, gardées en mémoire le temps de
 * la journée, et chargeurs associés.
 *
 * <p>Le Navigation Component détruit la vue de l'accueil dès qu'on change
 * d'onglet : sans ce cache, chaque retour relançait les requêtes (base,
 * parsing du mofonaina, résolution des favoris…) et réaffichait le skeleton.
 * Avec lui, le retour repose les cartes immédiatement.</p>
 *
 * <p>Les mêmes chargeurs servent au {@link #prefetch(Context)} lancé pendant
 * le splash : au tout premier affichage, l'accueil est déjà complet.</p>
 *
 * <p>Les données sont invalidées au changement de jour (voir {@link #dayKey()}).</p>
 */
public final class HomeCache {

    /** Préférences partagées de l'application (mêmes clés que les écrans). */
    private static final String PREFS_NAME = "app_settings";
    private static final String KEY_DICT_OFFSET = "dict_word_offset_";

    /** Tout ce qui est affiché sur l'accueil, prêt à être reposé. */
    static final class Snapshot {
        int dayKey;
        String reading;
        MofonainaData mofonaina;
        String mofonainaSignature;
        long mofonainaCheckedAt;
        PerikopaData perikopa;
        /** Faux quand la perikopa est masquée (aucune lecture ce jour-là). */
        boolean perikopaAvailable = true;
        String ainaDate;
        DictionaryEntry word;
        int wordOffset;
        List<History> history;
        String historySignature;
        List<String[]> favorites;
        String favoritesSignature;
        boolean favoritesOnlySelected;
    }

    /** Données de la carte perikopa (lecture du jour + habillage). */
    static final class PerikopaData {
        PerikopaDay day;
        String lohahevitra;
        boolean fallback;
        int color;
    }

    /** Favoris affichés sur l'accueil, textes déjà résolus. */
    static final class FavoritesData {
        List<String[]> shown;
        String signature;
        boolean onlySelected;
    }

    private static final Object LOCK = new Object();

    private static Snapshot snapshot;

    private HomeCache() {
    }

    /** Jour courant (année * 1000 + jour de l'année). */
    static int dayKey() {
        Calendar calendar = Calendar.getInstance();
        return calendar.get(Calendar.YEAR) * 1000
                + calendar.get(Calendar.DAY_OF_YEAR);
    }

    /** Données encore valables pour aujourd'hui, ou {@code null}. */
    static Snapshot peek() {
        synchronized (LOCK) {
            if (snapshot == null || snapshot.dayKey != dayKey()) return null;
            return snapshot;
        }
    }

    /** Snapshot du jour, créé (ou remis à zéro) au besoin. */
    static Snapshot current() {
        synchronized (LOCK) {
            int key = dayKey();
            if (snapshot == null || snapshot.dayKey != key) {
                snapshot = new Snapshot();
                snapshot.dayKey = key;
            }
            return snapshot;
        }
    }

    // =========================================================
    // PRÉCHARGEMENT (SPLASH)
    // =========================================================

    /** URL de la page d'accueil du mofonaina (source des lectures du jour). */
    private static final String MOFONAINA_URL = "https://www.fjkm.mg";

    /** Prévenu, sur le thread principal, de la fin d'une vérification. */
    public interface MofonainaListener {
        void onMofonaina(MofonainaData data);
    }

    private static final Object FETCH_LOCK = new Object();
    private static boolean mofonainaFetching;
    private static final List<MofonainaListener> mofonainaListeners = new ArrayList<>();

    /**
     * Vérifie le mofonaina en arrière-plan (réseau seulement si le cache HTML
     * n'est pas du jour). Une seule requête à la fois : un écran qui demande
     * la vérification pendant qu'elle tourne est prévenu à la fin, sans
     * relancer de téléchargement. Ne bloque pas : la requête a son thread.
     */
    public static void refreshMofonaina(Context context, MofonainaListener listener) {
        final Context appContext = context.getApplicationContext();

        synchronized (FETCH_LOCK) {
            if (listener != null) mofonainaListeners.add(listener);
            if (mofonainaFetching) return;
            mofonainaFetching = true;
        }

        new Thread(() -> {
            MofonainaData data = null;
            try {
                data = new MofonainaRepository(appContext).get(MOFONAINA_URL);
            } catch (Exception ignored) {
                // Pas de réseau : nouvelle tentative au prochain passage.
            }

            final MofonainaData result = data;
            final String signature = data != null ? mofonainaSignature(data) : null;

            boolean changed;
            synchronized (LOCK) {
                Snapshot snap = current();
                changed = signature != null && !signature.equals(snap.mofonainaSignature);
                if (changed) {
                    snap.mofonaina = data;
                    snap.mofonainaSignature = signature;
                }
                // Échec compris : inutile de réessayer tout de suite.
                snap.mofonainaCheckedAt = System.currentTimeMillis();
            }

            List<MofonainaListener> targets;
            synchronized (FETCH_LOCK) {
                mofonainaFetching = false;
                targets = new ArrayList<>(mofonainaListeners);
                mofonainaListeners.clear();
            }

            // Même contenu qu'à l'écran : rien à repeindre.
            if (!changed) return;
            new Handler(Looper.getMainLooper()).post(() -> {
                for (MofonainaListener target : targets) target.onMofonaina(result);
            });
        }, "mofonaina-refresh").start();
    }

    /**
     * Prépare en arrière-plan tout ce que l'accueil affiche. Appelé pendant
     * l'animation du splash : le premier écran est alors complet d'emblée.
     * À exécuter hors du thread principal.
     */
    public static void prefetch(Context context) {
        Context appContext = context.getApplicationContext();

        String reading = loadReading(appContext);
        if (reading != null) current().reading = reading;

        MofonainaData mofonaina = loadMofonainaFromCache(appContext);
        if (mofonaina != null) {
            Snapshot snap = current();
            snap.mofonaina = mofonaina;
            snap.mofonainaSignature = mofonainaSignature(mofonaina);
        }

        PerikopaData perikopa = loadPerikopa(appContext);
        if (perikopa != null) current().perikopa = perikopa;

        String ainaDate = loadAinaDate(appContext);
        if (ainaDate != null) current().ainaDate = ainaDate;

        List<History> history = loadHistory(appContext);
        Snapshot snap = current();
        snap.history = history;
        snap.historySignature = historySignature(history);

        FavoritesData favorites = loadFavorites(appContext);
        if (favorites != null) {
            snap = current();
            snap.favorites = favorites.shown;
            snap.favoritesSignature = favorites.signature;
            snap.favoritesOnlySelected = favorites.onlySelected;
        }

        int offset = dailyWordOffset(appContext);
        DictionaryEntry word = loadDailyWord(appContext, offset);
        snap = current();
        snap.word = word;
        snap.wordOffset = offset;
    }

    // =========================================================
    // CHARGEURS (mêmes données pour le splash et l'accueil)
    // =========================================================

    /** Lecture du jour (vakiteny anio). */
    static String loadReading(Context context) {
        try {
            return new ReadingService(context).getTodayReading();
        } catch (Exception e) {
            return null;
        }
    }

    /** Mofonaina depuis le cache HTML local (aucun réseau). */
    static MofonainaData loadMofonainaFromCache(Context context) {
        try {
            return new MofonainaRepository(context).getFromCache();
        } catch (Exception e) {
            return null;
        }
    }

    /** Signature du contenu mofonaina (pour éviter un re-rendu). */
    static String mofonainaSignature(MofonainaData data) {
        StringBuilder sb = new StringBuilder();
        sb.append(data.getTitle()).append('|')
                .append(data.getDate()).append('|')
                .append(data.getVerseOfDay()).append('|')
                .append(data.getBibleReading1()).append('|');
        if (data.getSong1() != null) sb.append(data.getSong1().getId());
        sb.append('|');
        if (data.getSong2() != null) sb.append(data.getSong2().getId());
        return sb.toString();
    }

    /** Carte perikopa du jour (ou la prochaine). */
    static PerikopaData loadPerikopa(Context context) {
        try {
            // Réglage : uniquement les jours où la perikopa existe. Sinon, on
            // retombe sur la prochaine (comportement d'origine).
            boolean onlyWhenAvailable = context
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(SettingsFragment.KEY_PERIKOPA_ONLY_WHEN_AVAILABLE, false);

            PerikopaService service = new PerikopaService(context);
            PerikopaDay day = service.getTodayPerikopa();

            // Si pas de perikopa aujourd'hui, prendre la prochaine
            boolean fallback = false;
            if (day.getVerses() == null || day.getVerses().isEmpty()) {
                if (onlyWhenAvailable) return null;
                day = service.getNextPerikopa();
                fallback = true;
            }

            PerikopaDay sorted = service.sortPerikopa(day);
            PerikopaData data = new PerikopaData();
            data.day = sorted;
            data.lohahevitra = service.getTodayLohahevitra();
            data.fallback = fallback;
            data.color = ColorManager.getLiturgicalColor(context, sorted.getSeason());
            return data;
        } catch (Exception e) {
            return null;
        }
    }

    /** Date affichée sur la carte Aina (resynchronise le JSON local). */
    static String loadAinaDate(Context context) {
        try {
            AinaMofonainaRepository repo = new AinaMofonainaRepository(context);
            repo.syncFromJson();
            MofonainaDay today = repo.getToday();
            return today != null ? formatDate(today.getDateIso()) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** yyyy-MM-dd -> "dd/MM/yyyy" (carte Aina). */
    private static String formatDate(String date) {
        try {
            String[] parts = date.split("-");
            int day = Integer.parseInt(parts[2]);
            int month = Integer.parseInt(parts[1]);
            int year = Integer.parseInt(parts[0]);
            return day + "/" + month + "/" + year;
        } catch (Exception e) {
            return date;
        }
    }

    /** Historique de lecture trié du plus récent au plus ancien. */
    static List<History> loadHistory(Context context) {
        List<History> sorted = new ArrayList<>();
        try {
            List<History> all = new HistoryService(context).getAllHistory();
            if (all != null) sorted.addAll(all);
        } catch (Exception ignored) {
        }
        sorted.sort((a, b) -> Long.compare(b.getTimestamp(), a.getTimestamp()));
        return sorted;
    }

    /** Signature de l'historique affiché (pour éviter un re-rendu). */
    static String historySignature(List<History> historyList) {
        StringBuilder sb = new StringBuilder();
        for (History history : historyList) {
            sb.append(history.getTimestamp()).append('|')
                    .append(history.getType()).append('|')
                    .append(history.getReading()).append('\n');
        }
        return sb.toString();
    }

    /** Favoris de l'accueil suivant le choix fait dans l'écran Favoris. */
    static FavoritesData loadFavorites(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(
                    FavoritesActivity.PREFS_NAME, Context.MODE_PRIVATE);
            boolean onlySelected = FavoritesActivity.MODE_SELECTED.equals(
                    prefs.getString(FavoritesActivity.KEY_FAVORITES_HOME_MODE,
                            FavoritesActivity.MODE_ALL));
            Set<String> selectedIds = new HashSet<>(prefs.getStringSet(
                    FavoritesActivity.KEY_FAVORITES_HOME_SELECTED, new HashSet<>()));

            FavoritesData result = new FavoritesData();
            result.onlySelected = onlySelected;

            BibleService bibleService = new BibleService(context);
            StringBuilder signature = new StringBuilder(onlySelected ? "selected:" : "all:");
            List<String[]> shown = new ArrayList<>();

            for (VerseMark mark : new MarkService(context).getFavorites()) {
                if (onlySelected && !selectedIds.contains(String.valueOf(mark.getId()))) {
                    continue;
                }
                signature.append(mark.getId()).append(',');
                String ref = mark.getBookShortName() + " " + mark.getChapter()
                        + ":" + mark.getVerseNumber();
                shown.add(new String[]{resolveFavoriteText(bibleService, mark), ref});
            }

            result.signature = signature.toString();
            result.shown = shown;
            return result;
        } catch (Exception e) {
            return null;
        }
    }

    /** Texte d'un verset favori (vide si le verset n'est pas dans la base). */
    private static String resolveFavoriteText(BibleService bibleService, VerseMark mark) {
        try {
            Book book = bibleService.findBookByBookName(mark.getBookShortName());
            if (book == null) return "";
            Reading reading = new Reading(book, mark.getChapter(), mark.getVerseNumber(),
                    mark.getChapter(), mark.getVerseNumber());
            List<Verse> verses = bibleService.getVerseObjectsFromReading(reading);
            if (verses != null && !verses.isEmpty() && verses.get(0).getText() != null) {
                return verses.get(0).getText().trim();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    /** Clé de préférence du tirage du mot du jour. */
    static String dailyWordOffsetKey() {
        return KEY_DICT_OFFSET + dayKey();
    }

    /** Décalage courant du mot du jour (0 = premier tirage du jour). */
    static int dailyWordOffset(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(dailyWordOffsetKey(), 0);
    }

    /** Mot du jour du dictionnaire biblique. */
    static DictionaryEntry loadDailyWord(Context context, int offset) {
        try {
            return DictionaryService.get(context).getDailyWord(offset);
        } catch (Exception e) {
            return null;
        }
    }
}
