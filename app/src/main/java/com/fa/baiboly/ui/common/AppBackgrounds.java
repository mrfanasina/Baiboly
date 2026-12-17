package com.fa.baiboly.ui.common;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fa.baiboly.R;
import com.google.android.material.card.MaterialCardView;

/**
 * Applique les photos de fond de l'application (dossier images/ici) sur les
 * écrans et le style choisi sur les cartes. Les écrans de lecture ne doivent
 * PAS appeler ce gestionnaire (voir BaibolyApp pour les exclusions).
 *
 * Chaque écran garde toujours la même photo : plus de changement aléatoire.
 * L'accueil utilise un fond choisi dans les paramètres (par défaut une image
 * fixe). Le fond des cartes se règle de deux façons :
 * <ul>
 *   <li>{@link #CARD_STYLE_IMAGE} (par défaut) : photo de chaque carte, lue
 *       dans {@code res/values/card_backgrounds.xml} ;</li>
 *   <li>{@link #CARD_STYLE_SOLID} : fond uni noir (mode sombre) ou blanc
 *       (mode clair), sans photo.</li>
 * </ul>
 */
public final class AppBackgrounds {

    public static final String PREFS_NAME = "app_settings";
    public static final String KEY_HOME_BACKGROUND = "home_background";
    /** Style des cartes : photo individuelle ou fond uni noir/blanc. */
    public static final String KEY_CARD_STYLE = "card_background_style";
    public static final String CARD_STYLE_IMAGE = "image";
    /** Cartes sur fond uni : noir en mode sombre, blanc en mode clair. */
    public static final String CARD_STYLE_SOLID = "solid";
    /** Ancienne valeur enregistrée du style supprimé (Liquid Glass). */
    private static final String LEGACY_CARD_STYLE_GLASS = "glass";

    private static final int[] PHOTOS = {
            R.drawable.fond_01, R.drawable.fond_02, R.drawable.fond_03,
            R.drawable.fond_04, R.drawable.fond_05, R.drawable.fond_06,
            R.drawable.fond_07, R.drawable.fond_08, R.drawable.fond_09,
            R.drawable.fond_10, R.drawable.fond_11, R.drawable.fond_12,
            R.drawable.fond_13, R.drawable.fond_14, R.drawable.fond_15
    };

    /**
     * Choix du fond de l'accueil. On écarte les deux images "chant" (fond_12,
     * fond_13) : elles sont réservées aux écrans de chant.
     */
    private static final int[] HOME_CHOICES = {
            R.drawable.fond_02, R.drawable.fond_03,
            R.drawable.fond_04, R.drawable.fond_05, R.drawable.fond_06,
            R.drawable.fond_07, R.drawable.fond_08, R.drawable.fond_09,
            R.drawable.fond_10, R.drawable.fond_11, R.drawable.fond_14,
            R.drawable.fond_100, R.drawable.fond_101, R.drawable.fond_102,
            R.drawable.fond_103, R.drawable.fond_104, R.drawable.fond_105,
            R.drawable.fond_107, R.drawable.fond_106, R.drawable.fond_108,
            R.drawable.fond_15, R.drawable.fond_109
    };

    private static final int DEFAULT_HOME = R.drawable.fond_08;

    private static final String HOME = "com.fa.baiboly.ui.home.HomeFragment";
    private static final String BAIBOLY = "com.fa.baiboly.ui.baiboly.BaibolyFragment";
    private static final String CHAPTER = "com.fa.baiboly.ui.baiboly.ChapterFragment";
    private static final String FIHIRANA = "com.fa.baiboly.ui.fihirana.FihiranaFragment";
    private static final String FANEKENA = "com.fa.baiboly.ui.fanekena.FanekenaFragment";
    private static final String SONG_PICKER = "com.fa.baiboly.ui.fandaharana.SongPickerSheet";
    private static final String BIBLE_PICKER = "com.fa.baiboly.ui.fandaharana.BiblePickerSheet";

    /** Clés des onglets principaux dont le fond est réglable. */
    public static final String SCREEN_HOME = HOME;
    public static final String SCREEN_BAIBOLY = BAIBOLY;
    public static final String SCREEN_FIHIRANA = FIHIRANA;
    public static final String SCREEN_FANEKENA = FANEKENA;

    private static final String KEY_SCREEN_BG_PREFIX = "screen_background_";
    /** Préfixe du fond choisi pour une carte précise. */
    private static final String KEY_CARD_BG_PREFIX = "card_background_";

    /** Voile posé sur la photo de l'écran, selon le mode clair/sombre. */
    private static int screenScrim(Context context, boolean night) {
        return ContextCompat.getColor(context,
                night ? R.color.bg_scrim_dark : R.color.bg_scrim_light);
    }

    /** Voile plus dense des cartes à photo, qui contiennent du texte. */
    private static int cardScrim(Context context, boolean night) {
        return ContextCompat.getColor(context,
                night ? R.color.card_scrim_dark : R.color.card_scrim_light);
    }

    /** Voile du verre des barres (toolbar) : la photo reste visible dessous. */
    private static int barScrim(Context context, boolean night) {
        return ContextCompat.getColor(context,
                night ? R.color.bar_scrim_dark : R.color.bar_scrim_light);
    }

    /**
     * Opacité du verre des barres : le contenu qui défile dessous reste
     * deviné (texte en filigrane), au lieu d'être totalement masqué.
     */
    private static final int BAR_ALPHA = 0xEF;
    /** Rayon des coins BAS des barres (barre du haut, bottom nav). */
    private static final float BAR_CORNER_RADIUS_DP = 22f;

    private static final SparseArray<Bitmap> CACHE = new SparseArray<>();

    /** Mapping carte -> photo lu une seule fois (voir mappedPhotoFor). */
    private static final SparseIntArray CARD_PHOTO_CACHE = new SparseIntArray();

    private AppBackgrounds() {
    }

    /** Style actuellement choisi pour les cartes (photo ou fond uni). */
    public static String getCardBackgroundStyle(Context context) {
        String saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CARD_STYLE, CARD_STYLE_IMAGE);
        boolean solid = CARD_STYLE_SOLID.equals(saved)
                || LEGACY_CARD_STYLE_GLASS.equals(saved);
        return solid ? CARD_STYLE_SOLID : CARD_STYLE_IMAGE;
    }

    public static void setCardBackgroundStyle(Context context, String style) {
        String value = CARD_STYLE_SOLID.equals(style)
                ? CARD_STYLE_SOLID : CARD_STYLE_IMAGE;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_CARD_STYLE, value).apply();
    }

    /** Images proposées pour le fond de l'accueil. */
    public static int[] getHomeBackgroundChoices() {
        return HOME_CHOICES.clone();
    }

    /** Image de fond de l'accueil actuellement choisie. */
    public static int getHomeBackground(Context context) {
        int saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_HOME_BACKGROUND, DEFAULT_HOME);
        return isHomeChoice(saved) ? saved : DEFAULT_HOME;
    }

    public static void setHomeBackground(Context context, int resId) {
        if (!isHomeChoice(resId)) {
            return;
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putInt(KEY_HOME_BACKGROUND, resId).apply();
    }

    /** Image de fond d'un onglet principal (accueil, Baiboly, Fihirana, Fanekena). */
    public static int getScreenBackground(Context context, String screenKey) {
        if (screenKey == null) return DEFAULT_HOME;
        if (HOME.equals(screenKey)) return getHomeBackground(context);
        int saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_SCREEN_BG_PREFIX + screenKey, 0);
        if (isHomeChoice(saved)) return saved;
        return defaultPhotoForKey(screenKey);
    }

    /** Enregistre le fond d'un onglet principal (0 = fond par défaut). */
    public static void setScreenBackground(Context context, String screenKey, int resId) {
        if (screenKey == null) return;
        if (HOME.equals(screenKey)) {
            setHomeBackground(context, resId);
            return;
        }
        android.content.SharedPreferences.Editor editor = context
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
        if (resId > 0 && isHomeChoice(resId)) {
            editor.putInt(KEY_SCREEN_BG_PREFIX + screenKey, resId);
        } else {
            editor.remove(KEY_SCREEN_BG_PREFIX + screenKey);
        }
        editor.apply();
    }

    /** Fond choisi pour une carte de l'accueil (0 = fond par défaut). */
    public static int getCardBackground(Context context, String cardKey) {
        if (cardKey == null || cardKey.isEmpty()) return 0;
        int saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CARD_BG_PREFIX + cardKey, 0);
        return isHomeChoice(saved) ? saved : 0;
    }

    /** Enregistre le fond d'une carte de l'accueil (0 = fond par défaut). */
    public static void setCardBackground(Context context, String cardKey, int resId) {
        if (cardKey == null || cardKey.isEmpty()) return;
        android.content.SharedPreferences.Editor editor = context
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
        if (resId > 0 && isHomeChoice(resId)) {
            editor.putInt(KEY_CARD_BG_PREFIX + cardKey, resId);
        } else {
            editor.remove(KEY_CARD_BG_PREFIX + cardKey);
        }
        editor.apply();
    }

    /** Images proposées pour le fond d'une carte de l'accueil. */
    public static int[] getCardBackgroundChoices() {
        return HOME_CHOICES.clone();
    }

    private static boolean isHomeChoice(int resId) {
        for (int choice : HOME_CHOICES) {
            if (choice == resId) {
                return true;
            }
        }
        return false;
    }

    /**
     * Pose la photo de l'écran et décore ses cartes. La photo dépend de la clé
     * de l'écran (classe du fragment ou de l'activité) : elle ne change pas
     * d'une ouverture à l'autre.
     */
    public static void applyScreen(@Nullable View root, @Nullable String screenKey) {
        applyScreen(root, screenKey, false);
    }

    public static void applyScreen(@Nullable View root, @Nullable String screenKey,
                                   boolean bottomSheet) {
        if (root == null || screenKey == null) {
            return;
        }
        Context context = root.getContext();
        boolean night = isNight(context);
        int scrim = screenScrim(context, night);
        int photoRes = photoForKey(context, screenKey);
        Bitmap bitmap = getBitmap(context, photoRes);
        if (bitmap != null) {
            String tag = screenKey + "#" + photoRes;
            // Pas de log : applyScreen est appelé à chaque création de vue.
            if (!tag.equals(root.getTag(R.id.tag_bg_screen))) {
                root.setTag(R.id.tag_bg_screen, tag);
                float topRadius = bottomSheet
                        ? 20f * context.getResources().getDisplayMetrics().density : 0f;
                root.setBackground(new PhotoBackgroundDrawable(bitmap, scrim, 0f, topRadius));
            }
        }

        // Sur l'écran de saisie du chant, seule la photo de fond compte : la
        // barre de recherche et les cartes gardent leur style.
        boolean allowCards = !bottomSheet && !FIHIRANA.equals(screenKey);
        decorateCards(root, root, photoRes, night, allowCards);
    }

    /**
     * Fond photographique d'une carte isolée, sur un écran qui n'a pas de
     * photo de fond (le voile reste le même que sur les cartes d'accueil).
     */
    public static void applyPhotoToCard(@NonNull MaterialCardView card, int photoRes) {
        if (photoRes == 0) {
            return;
        }
        Bitmap bitmap = getBitmap(card.getContext(), photoRes);
        if (bitmap == null) {
            return;
        }
        float radius = Math.max(0f, card.getRadius());
        rememberOriginalCardBackground(card);
        boolean night = isNight(card.getContext());
        card.setTag(R.id.tag_bg_card, "p:" + photoRes + ":" + night);
        card.setClipToOutline(true);
        card.setBackground(new PhotoBackgroundDrawable(bitmap,
                cardScrim(card.getContext(), night), radius));
    }

    /**
     * Photo d'une carte isolée, choisie dans {@code card_backgrounds.xml}.
     * Ne fait rien si la carte n'y figure pas (ou y vaut {@code @null}).
     */
    public static void applyPhotoToCard(@NonNull MaterialCardView card) {
        int photoRes = mappedPhotoFor(card.getContext(), card.getId());
        if (photoRes > 0) {
            applyPhotoToCard(card, photoRes);
        }
    }

    /**
     * Applique le verre flouté de l'écran à une vue quelconque (champ de
     * saisie, barre…). La photo de référence est lue sur le fond de l'écran.
     */
    public static void applyGlassSurface(@NonNull View view, float radiusDp) {
        View root = view;
        while (root.getTag(R.id.tag_bg_screen) == null) {
            android.view.ViewParent parent = root.getParent();
            if (!(parent instanceof View)) {
                break;
            }
            root = (View) parent;
        }

        int photoRes = 0;
        Object tag = root.getTag(R.id.tag_bg_screen);
        if (tag instanceof String) {
            String value = (String) tag;
            int separator = value.lastIndexOf('#');
            if (separator >= 0) {
                try {
                    photoRes = Integer.parseInt(value.substring(separator + 1));
                } catch (NumberFormatException ignored) {
                    photoRes = 0;
                }
            }
        }

        Context context = view.getContext();
        GlassCardHelper.Config config = GlassCardHelper.config(context);
        int scrim = screenScrim(context, config.night);
        float radius = radiusDp * context.getResources().getDisplayMetrics().density;
        view.setClipToOutline(true);
        view.setBackground(new GlassSurfaceDrawable(config, view, root, photoRes, scrim,
                radius));
    }

    /**
     * Pose la photo de l'écran derrière la barre du bas : les coins arrondis du
     * verre laissent ainsi voir le décor (au lieu du fond de fenêtre, noir en
     * mode sombre).
     */
    public static void applyBarBackdrop(@Nullable View root, int photoRes) {
        if (root == null || photoRes == 0) {
            return;
        }
        String tag = "backdrop#" + photoRes;
        if (tag.equals(root.getTag(R.id.tag_bg_screen))) {
            return;
        }
        Bitmap bitmap = getBitmap(root.getContext(), photoRes);
        if (bitmap == null) {
            return;
        }
        root.setTag(R.id.tag_bg_screen, tag);
        root.setBackground(new PhotoBackgroundDrawable(bitmap,
                screenScrim(root.getContext(), isNight(root.getContext())), 0f, 0f));
    }

    /** Réapplique le fond de l'accueil quand le choix a changé dans les paramètres. */
    public static void refreshHomeBackground(@Nullable View root) {
        applyScreen(root, HOME);
    }

    /**
     * Applique un verre flouté à une barre (toolbar) : la photo de l'écran est
     * recadrée sur les dimensions de la barre, floutée puis voilée. La barre
     * reste transparente (on devine la photo) tout en gardant un texte lisible.
     */
    public static void applyGlassBar(@Nullable View bar, int photoRes) {
        applyGlassBar(bar, photoRes, 0f, BAR_CORNER_RADIUS_DP);
    }

    /**
     * Variante avec coins arrondis sur mesure : la barre du haut arrondit le
     * bas, la barre de navigation arrondit le haut.
     */
    public static void applyGlassBar(@Nullable View bar, int photoRes,
                                     float topRadiusDp, float bottomRadiusDp) {
        if (bar == null || photoRes == 0) {
            return;
        }
        Context context = bar.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int width = bar.getWidth() > 0
                ? bar.getWidth()
                : context.getResources().getDisplayMetrics().widthPixels;
        int height = bar.getHeight() > 0 ? bar.getHeight() : Math.round(56 * density);
        boolean night = isNight(context);
        int scrim = barScrim(context, night);

        // Même barre, même photo, même taille, même thème : le verre déjà posé
        // est valable. La navigation applique la barre plusieurs fois par
        // destination, ce cache évite blur + décodage + setBackground inutiles.
        String key = photoRes + "@" + width + "x" + height + "#" + scrim
                + "*" + topRadiusDp + "," + bottomRadiusDp;
        if (key.equals(bar.getTag(R.id.tag_bg_bar))) {
            return;
        }

        Bitmap blurred = GlassBlur.backdrop(context, photoRes, width, height, scrim, 1.1f);
        if (blurred != null) {
            // Le voile est déjà dans le bitmap flouté : pas de second voile.
            // Légère transparence : le contenu qui défile sous la barre
            // transparaît en filigrane.
            PhotoBackgroundDrawable background =
                    new PhotoBackgroundDrawable(blurred, Color.TRANSPARENT, 0f,
                            topRadiusDp * density);
            background.setBottomCornerRadius(bottomRadiusDp * density);
            background.setAlpha(BAR_ALPHA);
            bar.setBackground(background);
        } else {
            bar.setBackgroundColor(scrim);
            bar.getBackground().setAlpha(BAR_ALPHA);
        }
        bar.setTag(R.id.tag_bg_bar, key);
    }

    /**
     * Photo de fond associée à un écran (classe d'activité ou de fragment).
     * Sert aussi à peindre la barre du haut en verre flouté.
     */
    public static int photoForScreen(Context context, String screenKey) {
        return photoForKey(context, screenKey);
    }

    /** Dans ces écrans, seule la photo de fond compte : les cartes gardent leur style. */
    private static int photoForKey(Context context, String screenKey) {
        if (HOME.equals(screenKey)) {
            return getHomeBackground(context);
        }
        if (BAIBOLY.equals(screenKey) || FIHIRANA.equals(screenKey)
                || FANEKENA.equals(screenKey)) {
            return getScreenBackground(context, screenKey);
        }
        return defaultPhotoForKey(screenKey);
    }

    /** Photo par défaut d'un écran quand aucun choix n'est enregistré. */
    private static int defaultPhotoForKey(String screenKey) {
        if (HOME.equals(screenKey)) {
            return DEFAULT_HOME;
        }
        if (BAIBOLY.equals(screenKey) || CHAPTER.equals(screenKey)) {
            return R.drawable.fond_12;
        }
        if (FIHIRANA.equals(screenKey)) {
            return R.drawable.fond_12; // "chant 1"
        }
        if (SONG_PICKER.equals(screenKey)) {
            return R.drawable.fond_12; // "chant"
        }
        if (BIBLE_PICKER.equals(screenKey)) {
            return R.drawable.fond_08;
        }
        int index = Math.floorMod(screenKey.hashCode(), PHOTOS.length);
        return PHOTOS[index];
    }

    private static void decorateCards(View view, View backgroundRoot, int screenPhoto,
                                      boolean night, boolean allowCards) {
        // Sous-arbre à laisser intact (ex. grille des livres : couleurs d'origine).
        if ("bg_no_cards".equals(view.getTag())) {
            return;
        }
        if (view instanceof MaterialCardView) {
            applyCardBackground((MaterialCardView) view, backgroundRoot, screenPhoto,
                    night, allowCards);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                decorateCards(group.getChildAt(i), backgroundRoot, screenPhoto, night,
                        allowCards);
            }
        }
    }

    /**
     * Applique le style choisi pour les cartes. On remplace le fond de la
     * carte (et non un enfant) pour ne pas modifier sa mesure : les cartes en
     * wrap_content conservent leur hauteur.
     *
     * <p>Photo : celle déclarée dans {@code res/values/card_backgrounds.xml}.
     * Une carte absente du fichier reçoit la photo de l'écran, sauf "Aina sy
     * Fahasalamana" (cardAina) qui garde son image de contenu.</p>
     */
    private static void applyCardBackground(MaterialCardView card, View backgroundRoot,
                                            int screenPhoto, boolean night,
                                            boolean allowCards) {
        if (!allowCards) {
            return;
        }

        Context context = card.getContext();
        if (CARD_STYLE_SOLID.equals(getCardBackgroundStyle(context))) {
            applySolidCard(card, night);
            return;
        }

        // Fond choisi pour cette carte précise dans les paramètres.
        String cardKey = cardKeyFor(card);
        int customPhoto = getCardBackground(context, cardKey);

        int photoRes;
        if (customPhoto > 0) {
            photoRes = customPhoto;
        } else {
            photoRes = mappedPhotoFor(context, card.getId());
            if (photoRes < 0) {
                // Carte personnalisée : photo de l'écran. La carte Aina garde
                // son image de contenu par défaut.
                photoRes = card.getTag(R.id.tag_home_custom) != null
                        ? screenPhoto
                        : (card.getId() == R.id.cardAina ? 0 : screenPhoto);
            }
        }
        if (photoRes == 0) {
            if (card.getTag(R.id.tag_bg_card) != null) {
                card.setTag(R.id.tag_bg_card, null);
                restoreOriginalCardBackground(card);
            }
            return;
        }
        String signature = "p:" + photoRes + ":" + night;
        if (signature.equals(card.getTag(R.id.tag_bg_card))
                && card.getBackground() instanceof PhotoBackgroundDrawable) {
            return;
        }
        Bitmap bitmap = getBitmap(context, photoRes);
        if (bitmap == null) {
            return;
        }
        rememberOriginalCardBackground(card);
        card.setTag(R.id.tag_bg_card, signature);
        float radius = Math.max(0f, card.getRadius());
        card.setClipToOutline(true);
        card.setBackground(new PhotoBackgroundDrawable(bitmap,
                cardScrim(context, night), radius));
    }

    /** Clé de réglage d'une carte de l'accueil (intégrée ou personnalisée). */
    private static String cardKeyFor(View card) {
        Object custom = card.getTag(R.id.tag_home_custom);
        if (custom instanceof String && !((String) custom).isEmpty()) {
            return (String) custom;
        }
        int id = card.getId();
        if (id == R.id.cardMofonaina) return "mofonaina";
        if (id == R.id.cardReading) return "reading";
        if (id == R.id.cardDictionary) return "diksionera";
        if (id == R.id.cardAina) return "aina";
        if (id == R.id.cardPerikopa) return "perikopa";
        if (id == R.id.cardHistory) return "history";
        if (id == R.id.cardFavorites) return "favorites";
        return null;
    }

    /** Mémorise le fond d'origine d'une carte avant de le remplacer. */
    private static void rememberOriginalCardBackground(MaterialCardView card) {
        if (card.getTag(R.id.tag_bg_card_original) == null) {
            card.setTag(R.id.tag_bg_card_original, card.getBackground());
        }
    }

    /** Remet le fond d'origine quand une carte revient au fond par défaut. */
    private static void restoreOriginalCardBackground(MaterialCardView card) {
        Object original = card.getTag(R.id.tag_bg_card_original);
        if (original instanceof android.graphics.drawable.Drawable) {
            card.setBackground((android.graphics.drawable.Drawable) original);
        }
    }

    /** Style "Mainty na fotsy" : fond uni, noir ou blanc selon le thème. */
    private static void applySolidCard(MaterialCardView card, boolean night) {
        rememberOriginalCardBackground(card);
        card.setTag(R.id.tag_bg_card, null);
        GradientDrawable background = new GradientDrawable();
        background.setColor(ContextCompat.getColor(card.getContext(),
                night ? R.color.card_solid_dark : R.color.card_solid_light));
        background.setCornerRadius(Math.max(0f, card.getRadius()));
        card.setClipToOutline(true);
        card.setBackground(background);
    }

    /**
     * Photo déclarée pour une carte dans {@code res/values/card_backgrounds.xml}.
     *
     * @return la ressource photo, {@code 0} si la carte y vaut {@code @null},
     *         ou {@code -1} si la carte n'y figure pas.
     */
    private static int mappedPhotoFor(Context context, int cardId) {
        if (cardId == View.NO_ID) {
            return -1;
        }
        // La table res/values/card_backgrounds.xml ne change pas au runtime :
        // on la lit une fois par carte au lieu de deux obtainTypedArray à
        // chaque décoration d'écran.
        synchronized (CARD_PHOTO_CACHE) {
            int cached = CARD_PHOTO_CACHE.get(cardId, Integer.MIN_VALUE);
            if (cached != Integer.MIN_VALUE) {
                return cached;
            }
        }

        int result = -1;
        TypedArray views = context.getResources()
                .obtainTypedArray(R.array.card_background_views);
        TypedArray photos = context.getResources()
                .obtainTypedArray(R.array.card_background_photos);
        try {
            int count = Math.min(views.length(), photos.length());
            for (int i = 0; i < count; i++) {
                if (views.getResourceId(i, 0) == cardId) {
                    result = photos.getResourceId(i, 0);
                    break;
                }
            }
        } finally {
            views.recycle();
            photos.recycle();
        }

        synchronized (CARD_PHOTO_CACHE) {
            CARD_PHOTO_CACHE.put(cardId, result);
        }
        return result;
    }

    static boolean isNight(Context context) {
        int mode = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    private static Bitmap getBitmap(Context context, int resId) {
        synchronized (CACHE) {
            Bitmap cached = CACHE.get(resId);
            if (cached != null && !cached.isRecycled()) {
                return cached;
            }
            Bitmap bitmap = BitmapFactory.decodeResource(context.getResources(), resId);
            if (bitmap != null) {
                CACHE.put(resId, bitmap);
            }
            return bitmap;
        }
    }
}
