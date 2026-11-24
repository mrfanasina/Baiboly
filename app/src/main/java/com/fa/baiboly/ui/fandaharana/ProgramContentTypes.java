package com.fa.baiboly.ui.fandaharana;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

import com.fa.baiboly.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Catalogue central des types de contenus que peut contenir un programme.
 * Chaque type porte son libellé, son icône et sa couleur (cercle coloré
 * du même style que les items existants). Les libellés et les couleurs
 * sont des ressources ({@code strings.xml} / {@code colors.xml}).
 */
public final class ProgramContentTypes {

    public static class TypeDef {
        public final String id;
        @StringRes public final int labelRes;
        @DrawableRes public final int iconRes;
        @ColorRes public final int colorRes;

        public TypeDef(String id, @StringRes int labelRes,
                       @DrawableRes int iconRes, @ColorRes int colorRes) {
            this.id = id;
            this.labelRes = labelRes;
            this.iconRes = iconRes;
            this.colorRes = colorRes;
        }
    }

    // Couleurs de l'app (mêmes teintes que les items existants)
    @ColorRes public static final int COLOR_VERSE = R.color.type_verse;
    @ColorRes public static final int COLOR_SONG = R.color.type_song;
    @ColorRes public static final int COLOR_FANEKENA = R.color.type_fanekena;

    /** Tous les types (catalogue complet, pour afficher les anciens items). */
    public static final List<TypeDef> TYPES = new ArrayList<>();

    /**
     * Types proposés à l'ajout : uniquement ce que l'app sait lire
     * (vakiteny, hira, fanekena). Les autres types ne servaient à rien :
     * aucun lecteur ne peut les ouvrir.
     */
    public static final List<TypeDef> SELECTABLE = new ArrayList<>();

    static {
        SELECTABLE.add(new TypeDef("verse", R.string.type_label_verse,
                R.drawable.ic_bible, COLOR_VERSE));
        SELECTABLE.add(new TypeDef("song", R.string.type_label_song,
                R.drawable.ic_music_note, COLOR_SONG));
        SELECTABLE.add(new TypeDef("fanekena", R.string.type_label_fanekena,
                R.drawable.ic_dashboard_black_24dp, COLOR_FANEKENA));

        // Catalogue complet conservé pour l'affichage des anciens items
        TYPES.addAll(SELECTABLE);
        TYPES.add(new TypeDef("prayer", R.string.type_label_prayer,
                R.drawable.ic_prayer, R.color.type_prayer));
        TYPES.add(new TypeDef("text", R.string.type_label_text,
                R.drawable.ic_note, R.color.type_text));
        TYPES.add(new TypeDef("preaching", R.string.type_label_preaching,
                R.drawable.ic_mic, R.color.type_preaching));
        TYPES.add(new TypeDef("study", R.string.type_label_study,
                R.drawable.ic_study, R.color.type_study));
        TYPES.add(new TypeDef("announcement", R.string.type_label_announcement,
                R.drawable.ic_apps, R.color.type_announcement));
        TYPES.add(new TypeDef("event", R.string.type_label_event,
                R.drawable.ic_event, R.color.type_event));
        TYPES.add(new TypeDef("image", R.string.type_label_image,
                R.drawable.ic_image, R.color.type_image));
        TYPES.add(new TypeDef("audio", R.string.type_label_audio,
                R.drawable.ic_audio, R.color.type_audio));
        TYPES.add(new TypeDef("video", R.string.type_label_video,
                R.drawable.ic_video, R.color.type_video));
        TYPES.add(new TypeDef("document", R.string.type_label_document,
                R.drawable.ic_document, R.color.type_document));
        TYPES.add(new TypeDef("link", R.string.type_label_link,
                R.drawable.ic_link, R.color.type_link));
        TYPES.add(new TypeDef("other", R.string.type_label_other,
                R.drawable.ic_apps, R.color.type_other));
    }

    /** Vrai si l'app a un lecteur pour ce type (lisible en session). */
    public static boolean isReadable(String typeId) {
        return "verse".equals(typeId)
                || "song".equals(typeId)
                || "fanekena".equals(typeId);
    }

    /** Type par id (null si inconnu). */
    public static TypeDef byId(String id) {
        if (id == null) return null;
        for (TypeDef t : TYPES) {
            if (t.id.equals(id)) return t;
        }
        return null;
    }

    /** Couleur d'un type (fallback vert Vakiteny). */
    @ColorRes
    public static int colorResOf(String typeId) {
        TypeDef t = byId(typeId);
        return t != null ? t.colorRes : COLOR_VERSE;
    }

    /** Icône d'un type (fallback icône Bible). */
    @DrawableRes
    public static int iconOf(String typeId) {
        TypeDef t = byId(typeId);
        return t != null ? t.iconRes : R.drawable.ic_bible;
    }

    /** Libellé d'un type (fallback "Vakiteny"). */
    @StringRes
    public static int labelResOf(String typeId) {
        TypeDef t = byId(typeId);
        return t != null ? t.labelRes : R.string.type_label_verse;
    }
}
