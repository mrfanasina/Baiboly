package com.fa.baiboly.ui.verses;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.style.AlignmentSpan;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.SuperscriptSpan;
import android.text.style.UnderlineSpan;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fa.baiboly.R;
import com.fa.baiboly.data.bible.BibleService;
import com.fa.baiboly.data.dictionary.DictionaryService;
import com.fa.baiboly.data.parser.BibleRefParser;
import com.fa.baiboly.data.marks.MarkService;
import com.fa.baiboly.models.Annotation;
import com.fa.baiboly.models.DictionaryLink;
import com.fa.baiboly.models.Reading;
import com.fa.baiboly.models.Verse;
import com.fa.baiboly.models.VerseMark;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Construit le SpannableStringBuilder d'une lecture : cartes de chapitre,
 * titres, numéros, surlignages persistants, favoris, sélection, annotations
 * et références bibliques cliquables.
 *
 * Un renderer indépendant de toute Activity permet au même rendu d'être
 * utilisé par toutes les pages du ViewPager2 (VersePageFragment), avec
 * exactement les mêmes fonctionnalités quel que soit le mode d'ouverture.
 */
public final class VerseTextRenderer {

    /** Familles de couleur : la teinte réelle est résolue selon le thème. */
    public static final String[] HIGHLIGHT_FAMILIES = {
            "yellow", "green", "blue", "pink"
    };

    /** Préférence "un verset par ligne" : true = chaque verset commence
     *  sur une nouvelle ligne, false = texte courant (comportement initial). */
    public static final String KEY_VERSE_PER_LINE = "verse_per_line";

    /** Lit la préférence "verset à la ligne" (false par défaut). */
    public static boolean isVersePerLine(@NonNull Context context) {
        return context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
                .getBoolean(KEY_VERSE_PER_LINE, false);
    }

    /** Callbacks du renderer, fournis par l'écran hôte. */
    public interface Callbacks {

        /** Tap sur une annotation -> afficher la bulle d'explication. */
        void onAnnotationClicked(String word, String annotation);

        /** Tap sur une référence biblique soulignée -> ouvrir l'aperçu. */
        void onBibleReferenceClicked(String reference);

        /** Tap sur un verset -> bascule de la sélection. */
        void onVerseToggled(int chapter, int verseNumber);

        /** Tap sur la carte de chapitre ("LIOKA | 1") -> sélecteur. */
        void onChapterCardClicked(int chapter);
    }

    private final BibleService bibleService;

    /** Dictionnaire : tous ses mots sont soulignés dans le texte biblique. */
    private final DictionaryService dictionaryService;

    /** Clés de sélection "chapitre:verset" en cours (peut être null). */
    private final Set<String> selectedVerseKeys;

    private final Callbacks callbacks;

    private final boolean nightMode;

    /** Contexte de l'écran : résolution des couleurs de surlignage. */
    private final Context context;

    public VerseTextRenderer(@NonNull Context context,
                             @NonNull BibleService bibleService,
                             @Nullable Set<String> selectedVerseKeys,
                             @Nullable Callbacks callbacks) {
        this.context = context;
        this.bibleService = bibleService;
        this.dictionaryService = DictionaryService.get(context);
        this.selectedVerseKeys = selectedVerseKeys;
        this.callbacks = callbacks;
        this.nightMode = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    // =====================================================
    // API PRINCIPALE
    // =====================================================

    /**
     * Construit le texte formaté complet d'une lecture, liens compris.
     *
     * @param context     contexte pour les couleurs du thème
     * @param verseList   versets de la lecture (ordre base de données)
     * @param reading     lecture en cours (livre / chapitre de départ)
     * @param markService service des marques (surlignages + favoris), ou null
     */
    public SpannableStringBuilder buildReadingText(@NonNull Context context,
                                                   @NonNull List<Verse> verseList,
                                                   @NonNull Reading reading,
                                                   @Nullable MarkService markService) {
        return buildReadingBase(context, verseList, reading, markService).withLinks();
    }

    /**
     * Construit le texte de base d'une lecture, sans les liens du dictionnaire
     * ni les références bibliques cliquables. Le rendu est assez léger pour
     * être posé immédiatement sur le thread principal ; les liens sont ensuite
     * calculés hors UI par {@link RenderedText#withLinks()}. Toutes les autres
     * mises en forme (cartes, titres, numéros, marques, favoris, sélection,
     * annotations) sont déjà présentes.
     */
    public RenderedText buildReadingBase(@NonNull Context context,
                                         @NonNull List<Verse> verseList,
                                         @NonNull Reading reading,
                                         @Nullable MarkService markService) {

        SpannableStringBuilder builder = new SpannableStringBuilder();
        List<LinkTarget> linkTargets = new ArrayList<>();
        boolean versePerLine = isVersePerLine(context);

        int primaryColor = ContextCompat.getColor(context, R.color.teal_200);
        int titleColor = ContextCompat.getColor(context, R.color.title_gray);

        int currentChapter = reading.getStartChapter();

        int bookColor;
        try {
            bookColor = Color.parseColor(reading.getBook().getColor());
        } catch (Exception e) {
            bookColor = primaryColor;
        }

        String bookShortName = reading.getBook().getShortName();
        String bookLongName = (reading.getBook().getLongName() != null)
                ? reading.getBook().getLongName() : bookShortName;

        // Marques du chapitre courant (highlight + favoris), rechargées
        // à chaque changement de chapitre dans la lecture.
        Map<Integer, List<VerseMark>> currentChapterMarks = new HashMap<>();

        int previousVerseNumber = -1;

        for (int i = 0; i < verseList.size(); i++) {

            Verse v = verseList.get(i);
            int verseNumber = v.getNumber();

            // =====================================================
            // CARTES DE CHAPITRE (au changement de chapitre)
            // =====================================================
            if (i == 0 || verseNumber < previousVerseNumber) {

                if (i > 0) {
                    currentChapter++;
                    builder.append("\n\n\n");
                }

                if (markService != null) {
                    currentChapterMarks = markService.getMarksForChapter(
                            bookShortName, currentChapter);
                } else {
                    currentChapterMarks.clear();
                }

                appendChapterCard(builder, bookLongName, currentChapter, bookColor);
            }

            previousVerseNumber = verseNumber;

            // =====================================================
            // TITRE DE PÉRICOPÉ
            // =====================================================
            if (v.getTitle() != null && !v.getTitle().trim().isEmpty()) {

                int startTitle = builder.length();

                builder.append("\n").append(v.getTitle().trim()).append("\n");
                int endTitle = builder.length();

                builder.setSpan(
                        new AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                        startTitle, endTitle,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

                builder.setSpan(
                        new StyleSpan(Typeface.BOLD_ITALIC),
                        startTitle, endTitle,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

                builder.setSpan(
                        new ForegroundColorSpan(titleColor),
                        startTitle, endTitle,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

                builder.setSpan(
                        new RelativeSizeSpan(0.85f),
                        startTitle, endTitle,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            // =====================================================
            // TEXTE DU VERSET
            // =====================================================
            // Option "un verset par ligne" : saut de ligne AVANT chaque
            // verset (pas avant le premier de la page).
            if (versePerLine && i > 0) {
                builder.append("\n");
            }
            // =====================================================
            // NUMÉRO DE VERSET
            // =====================================================
            String vNumStr = verseNumber + " ";

            int startNum = builder.length();
            builder.append(vNumStr);
            int endNum = builder.length();

            builder.setSpan(new ForegroundColorSpan(primaryColor),
                    startNum, endNum, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            builder.setSpan(new RelativeSizeSpan(0.7f),
                    startNum, endNum, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            builder.setSpan(new StyleSpan(Typeface.BOLD),
                    startNum, endNum, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            builder.setSpan(new SuperscriptSpan(),
                    startNum, endNum, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);



            String rawText = v.getText()
                    .replace("\n", " ")
                    .replace("\r", "")
                    .trim() + " ";

            int verseTextStart = builder.length();
            builder.append(rawText);
            int verseFullEnd = builder.length();

            final int chapterForSpan = currentChapter;

            // Span invisible retrouvé au moment du tap (chapitre + numéro)
            builder.setSpan(
                    new VerseRangeSpan(chapterForSpan, verseNumber),
                    startNum, verseFullEnd,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

            // =====================================================
            // SURLIGNAGE PERSISTANT + FAVORI (base de données)
            // =====================================================
            boolean isFavoriteVerse = false;

            List<VerseMark> marksHere = currentChapterMarks.get(verseNumber);
            if (marksHere != null) {
                for (VerseMark m : marksHere) {

                    if (MarkService.TYPE_HIGHLIGHT.equals(m.getType())) {

                        builder.setSpan(
                                new BackgroundColorSpan(resolveHighlightColor(m.getColor())),
                                startNum, verseFullEnd,
                                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

                        builder.setSpan(
                                new ForegroundColorSpan(getHighlightTextColor()),
                                verseTextStart, verseFullEnd,
                                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

                    } else if (MarkService.TYPE_FAVORITE.equals(m.getType())) {
                        isFavoriteVerse = true;
                    }
                }
            }

            // Favori : colore tout le verset (prend le pas sur le surlignage)
            if (isFavoriteVerse) {
                builder.setSpan(
                        new ForegroundColorSpan(getFavoriteColor()),
                        startNum, verseFullEnd,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            // =====================================================
            // SÉLECTION EN COURS : soulignement
            // =====================================================
            if (selectedVerseKeys != null
                    && selectedVerseKeys.contains(chapterForSpan + ":" + verseNumber)) {
                builder.setSpan(
                        new UnderlineSpan(),
                        startNum, verseFullEnd,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            // =====================================================
            // ANNOTATIONS + RÉFÉRENCES BIBLIQUES CLIQUABLES
            // =====================================================
            List<Annotation> annotations = bibleService.getAnnotationsForVerse(v.getId());

            List<int[]> annotationRanges = new ArrayList<>();

            for (Annotation ann : annotations) {

                int start = verseTextStart + ann.getStartPosition();
                int end = verseTextStart + ann.getEndPosition();

                if (start < 0 || end > builder.length() || start >= end) {
                    continue;
                }

                annotationRanges.add(new int[]{start, end});
            }

            // Les liens ne sont pas posés ici : ils demandent une lecture DB
            // par verset et une détection de références. On mémorise seulement
            // les cibles pour les calculer hors du thread principal.
            linkTargets.add(new LinkTarget(rawText, verseTextStart, v.getId(),
                    chapterForSpan, annotationRanges));

            for (Annotation ann : annotations) {

                int start = verseTextStart + ann.getStartPosition();
                int end = verseTextStart + ann.getEndPosition();

                if (start < 0 || end > builder.length() || start >= end) {
                    continue;
                }

                builder.setSpan(new ForegroundColorSpan(primaryColor),
                        start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                builder.setSpan(new StyleSpan(Typeface.BOLD),
                        start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                builder.setSpan(new AnnotationMarker(ann.getAnnotation()),
                        start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                builder.setSpan(new UnderlineSpan(),
                        start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        return new RenderedText(builder, linkTargets, bookShortName);
    }

    /**
     * Texte de base d'une lecture + les cibles nécessaires pour y ajouter les
     * liens. Obtenu par {@link #buildReadingBase}, il peut être affiché tout
     * de suite ; {@link #withLinks()} produit alors la version complète.
     */
    public final class RenderedText {

        private final SpannableStringBuilder base;
        private final List<LinkTarget> targets;
        private final String bookShortName;

        RenderedText(SpannableStringBuilder base, List<LinkTarget> targets,
                     String bookShortName) {
            this.base = base;
            this.targets = targets;
            this.bookShortName = bookShortName;
        }

        /** Texte immédiatement affichable, sans liens. */
        public SpannableStringBuilder getBase() {
            return base;
        }

        /**
         * Copie le texte de base et y ajoute les références bibliques et les
         * mots du dictionnaire. La copie n'est pas modifiée après coup : elle
         * peut être calculée hors UI puis posée d'un seul setText().
         */
        public SpannableStringBuilder withLinks() {
            if (targets.isEmpty()) {
                return base;
            }
            SpannableStringBuilder full = new SpannableStringBuilder(base);
            for (LinkTarget target : targets) {
                addBibleReferenceSpans(full, target.rawText, target.textStart,
                        target.annotationRanges, bookShortName, target.chapter);
                addDictionarySpans(full, target.rawText, target.textStart,
                        target.verseId);
            }
            return full;
        }
    }

    /** Cibles de liens d'un verset, dans l'ordre du texte. */
    private static final class LinkTarget {
        final String rawText;
        final int textStart;
        final int verseId;
        final int chapter;
        final List<int[]> annotationRanges;

        LinkTarget(String rawText, int textStart, int verseId, int chapter,
                   List<int[]> annotationRanges) {
            this.rawText = rawText;
            this.textStart = textStart;
            this.verseId = verseId;
            this.chapter = chapter;
            this.annotationRanges = annotationRanges;
        }
    }

    // =====================================================
    // CARTES DE CHAPITRE
    // =====================================================

    private void appendChapterCard(SpannableStringBuilder builder,
                                   String bookLongName,
                                   int currentChapter,
                                   int bookColor) {

        String cardText = bookLongName.toUpperCase() + " | " + currentChapter;

        int startCard = builder.length();
        builder.append(cardText);
        int endCard = builder.length();

        builder.setSpan(new ChapterCardSpan(bookColor, Color.WHITE, cardText),
                startCard, endCard, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        builder.setSpan(new StyleSpan(Typeface.BOLD),
                startCard, endCard, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        builder.setSpan(new RelativeSizeSpan(1.1f),
                startCard, endCard, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        builder.setSpan(new AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                startCard, endCard, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

        // Carte cliquable sans changer son apparence (aucun soulignement,
        // aucune couleur ajoutée) : ouvre le choix livre / chapitre.
        if (callbacks != null) {
            final int chapterForClick = currentChapter;
            builder.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    callbacks.onChapterCardClicked(chapterForClick);
                }

                @Override
                public void updateDrawState(@NonNull TextPaint ds) {
                    // Apparence de la carte inchangée.
                }
            }, startCard, endCard, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        builder.append("\n\n");
    }

    // =====================================================
    // RÉFÉRENCES BIBLIQUES CLIQUABLES
    // =====================================================

    private void addBibleReferenceSpans(SpannableStringBuilder builder,
                                        String rawText,
                                        int textStart,
                                        List<int[]> excludedRanges,
                                        String bookName,
                                        int chapter) {

        if (callbacks == null) return;

        List<BibleRefParser.DetectedRef> detected =
                BibleRefParser.detectReferences(rawText, bookName, chapter);

        for (BibleRefParser.DetectedRef dr : detected) {

            int start = textStart + dr.start;
            int end = textStart + dr.end;

            if (overlapsAnyRange(excludedRanges, start, end)) {
                continue;
            }

            final String reference = dr.reference;

            builder.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    callbacks.onBibleReferenceClicked(reference);
                }

                @Override
                public void updateDrawState(@NonNull TextPaint ds) {
                    ds.setUnderlineText(true);
                }
            }, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    // =====================================================
    // DICTIONNAIRE : MOTS SOULIGNÉS ET CLIQUABLES
    // =====================================================

    /**
     * Souligne chaque occurrence d'un mot du dictionnaire dans le verset.
     * Les positions viennent de dictionary_links (calculées sur le texte exact
     * de la base) ; un repli localise le mot si le texte affiché a été
     * légèrement ajusté (espaces de début/fin).
     */
    private void addDictionarySpans(SpannableStringBuilder builder,
                                    String rawText,
                                    int textStart,
                                    int verseId) {

        List<DictionaryLink> links = dictionaryService.getLinksForVerse(verseId);
        if (links == null || links.isEmpty()) return;

        int textEnd = textStart + rawText.length();

        for (DictionaryLink link : links) {

            String word = link.getWord();
            if (word == null || word.isEmpty()) continue;

            int start = textStart + link.getStartPosition();
            int end = textStart + link.getEndPosition();

            boolean exact = start >= textStart
                    && end <= textEnd
                    && end - start == word.length()
                    && rawText.regionMatches(true, start - textStart, word, 0, word.length());

            if (!exact) {
                int found = findNearestWord(rawText, word, link.getStartPosition());
                if (found < 0) continue;
                start = textStart + found;
                end = start + word.length();
            }

            builder.setSpan(
                    new DictionaryWordSpan(link.getDictId()),
                    start, end,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** Occurrence du mot la plus proche de la position attendue. */
    private static int findNearestWord(String text, String word, int expected) {

        if (text == null || word == null || word.isEmpty()) return -1;

        int best = -1;
        int bestDistance = Integer.MAX_VALUE;
        int last = text.length() - word.length();

        for (int i = 0; i <= last; i++) {
            if (text.regionMatches(true, i, word, 0, word.length())) {
                int distance = Math.abs(i - expected);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = i;
                }
            }
        }

        return best;
    }

    /**
     * Mot du dictionnaire : souligné, et un tap ouvre sa fiche détaillée.
     * Le tap est traité par le lecteur (VersePageFragment), qui cherche les
     * ClickableSpan sous le doigt après les annotations.
     */
    private static final class DictionaryWordSpan extends ClickableSpan {

        private final int dictId;

        DictionaryWordSpan(int dictId) {
            this.dictId = dictId;
        }

        @Override
        public void onClick(@NonNull View widget) {
            Intent intent = new Intent(widget.getContext(),
                    com.fa.baiboly.ui.dictionary.DictionaryDetailActivity.class);
            intent.putExtra(
                    com.fa.baiboly.ui.dictionary.DictionaryDetailActivity.EXTRA_DICT_ID,
                    dictId);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            widget.getContext().startActivity(intent);
        }

        @Override
        public void updateDrawState(@NonNull TextPaint ds) {
            ds.setUnderlineText(true);
        }
    }

    private boolean overlapsAnyRange(List<int[]> ranges, int start, int end) {
        for (int[] r : ranges) {
            if (start < r[1] && end > r[0]) {
                return true;
            }
        }
        return false;
    }

    // =====================================================
    // COULEURS THÈME CLAIR / SOMBRE
    // =====================================================

    /** Résout la couleur de fond d'un surlignage (teintes douces en sombre). */
    public int resolveHighlightColor(String stored) {

        if (stored == null) stored = "";

        switch (stored) {
            case "yellow":
                return ContextCompat.getColor(context, R.color.verse_highlight_night);
            case "green":
                return ContextCompat.getColor(context, R.color.verse_highlight_green_night);
            case "blue":
                return ContextCompat.getColor(context, R.color.verse_highlight_blue_night);
            case "pink":
                return ContextCompat.getColor(context, R.color.verse_highlight_pink_night);
            default:
                try {
                    return Color.parseColor(stored);
                } catch (Exception e) {
                    return ContextCompat.getColor(context, nightMode
                            ? R.color.verse_highlight_yellow_night
                            : R.color.verse_highlight_yellow);
                }
        }
    }

    /** Couleur du texte sur un verset surligné (lisible quel que soit le thème). */
    public int getHighlightTextColor() {
        return ContextCompat.getColor(context, nightMode
                ? R.color.verse_highlight_text_night
                : R.color.verse_highlight_text_light);
    }

    /** Couleur du texte d'un verset favori. */
    public int getFavoriteColor() {
        return ContextCompat.getColor(context, nightMode
                ? R.color.verse_favorite_text_night
                : R.color.verse_favorite_text_light);
    }
}
