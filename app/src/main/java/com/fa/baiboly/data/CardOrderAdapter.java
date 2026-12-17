package com.fa.baiboly.data;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.fa.baiboly.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Adapter de la liste « Filaharana mofonaina » des paramètres.
 *
 * <p>Chaque ligne porte l'ordre (glisser-déposer), un interrupteur
 * « hita / tsy hita » et, pour une carte personnalisée, un bouton de
 * suppression.</p>
 */
public class CardOrderAdapter extends RecyclerView.Adapter<CardOrderAdapter.ViewHolder> {

    /** Une ligne de la liste : carte intégrée ou carte personnalisée. */
    public static final class Item {
        public final String id;
        public final String label;
        public final String subtitle;
        public boolean visible;
        public final boolean custom;

        public Item(String id, String label, String subtitle,
                    boolean visible, boolean custom) {
            this.id = id;
            this.label = label;
            this.subtitle = subtitle != null ? subtitle : "";
            this.visible = visible;
            this.custom = custom;
        }
    }

    public interface Listener {
        void onOrderChanged(List<String> newOrder);

        void onCardSettings(String cardId);

        void onCustomDeleted(String cardId);
    }

    private final List<Item> items;

    public CardOrderAdapter(List<Item> items, Listener listener) {
        this.items = new ArrayList<>(items);
        this.listener = listener;
    }

    private final Listener listener;

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_card_order, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Item item = items.get(position);
        holder.textCardName.setText(item.label);
        holder.textCardSubtitle.setText(item.subtitle);
        holder.textCardSubtitle.setVisibility(
                item.subtitle.isEmpty() ? View.GONE : View.VISIBLE);

        holder.btnDelete.setVisibility(item.custom ? View.VISIBLE : View.GONE);
        holder.btnDelete.setOnClickListener(v -> {
            if (listener != null) listener.onCustomDeleted(item.id);
        });

        holder.btnSettings.setOnClickListener(v -> {
            if (listener != null) listener.onCardSettings(item.id);
        });
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onCardSettings(item.id);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    /** Déplace une ligne (glisser-déposer) et enregistre le nouvel ordre. */
    public void moveItem(int fromPosition, int toPosition) {
        if (fromPosition < 0 || toPosition < 0
                || fromPosition >= items.size() || toPosition >= items.size()) {
            return;
        }
        Collections.swap(items, fromPosition, toPosition);
        notifyItemMoved(fromPosition, toPosition);
        notifyOrderChanged();
    }

    /** Met à jour l'état « affichée / masquée » d'une ligne. */
    public void updateVisibility(String cardId, boolean visible) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id.equals(cardId)) {
                items.get(i).visible = visible;
                notifyItemChanged(i);
                return;
            }
        }
    }

    /** Retire une carte personnalisée de la liste (déjà supprimée du stockage). */
    public void removeById(String cardId) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id.equals(cardId)) {
                items.remove(i);
                notifyItemRemoved(i);
                notifyOrderChanged();
                return;
            }
        }
    }

    private void notifyOrderChanged() {
        if (listener != null) listener.onOrderChanged(getCurrentOrder());
    }

    public List<String> getCurrentOrder() {
        List<String> order = new ArrayList<>();
        for (Item item : items) order.add(item.id);
        return order;
    }

    /** Libellé d'une carte intégrée de l'accueil. */
    public static String labelFor(String id) {
        switch (id) {
            case "aina": return "Aina sy Fahasalamana";
            case "mofonaina": return "Mofonaina";
            case "reading": return "Vakiteny anio";
            case "diksionera": return "Diksionera Baiboly";
            case "perikopa": return "Perikopa";
            case "history": return "Novakiana farany";
            case "favorites": return "Tianao indrindra";
            default: return id;
        }
    }

    public static boolean isBuiltIn(String id) {
        return getDefaultOrder().contains(id);
    }

    /**
     * Complète un ordre enregistré : les cartes ajoutées depuis (favoris…)
     * sont placées à la fin plutôt que d'être oubliées.
     */
    public static List<String> normalize(List<String> saved) {
        List<String> order = new ArrayList<>();
        if (saved != null) {
            for (String id : saved) {
                if (id != null && !id.trim().isEmpty() && !order.contains(id.trim())) {
                    order.add(id.trim());
                }
            }
        }
        for (String id : getDefaultOrder()) {
            if (!order.contains(id)) {
                order.add(id);
            }
        }
        return order;
    }

    /** Ordre par défaut des cartes de l'accueil. */
    public static List<String> getDefaultOrder() {
        List<String> order = new ArrayList<>();
        order.add("mofonaina");
        order.add("reading");
        order.add("diksionera");
        order.add("aina");
        order.add("perikopa");
        order.add("history");
        // Nouvelle carte : par défaut tout en bas (déplaçable comme les autres).
        order.add("favorites");
        return order;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView textCardName;
        TextView textCardSubtitle;
        ImageButton btnDelete;
        ImageButton btnSettings;

        ViewHolder(View itemView) {
            super(itemView);
            textCardName = itemView.findViewById(R.id.textCardName);
            textCardSubtitle = itemView.findViewById(R.id.textCardSubtitle);
            btnDelete = itemView.findViewById(R.id.btnDeleteCard);
            btnSettings = itemView.findViewById(R.id.btnCardSettings);
        }
    }

    /** Glisser-déposer vertical (l'ordre est enregistré à chaque déplacement). */
    public static class CardTouchHelperCallback extends ItemTouchHelper.Callback {

        private final CardOrderAdapter adapter;

        public CardTouchHelperCallback(CardOrderAdapter adapter) {
            this.adapter = adapter;
        }

        @Override
        public int getMovementFlags(RecyclerView recyclerView,
                                    RecyclerView.ViewHolder viewHolder) {
            int dragFlags = ItemTouchHelper.UP | ItemTouchHelper.DOWN;
            return makeMovementFlags(dragFlags, 0);
        }

        @Override
        public boolean onMove(RecyclerView recyclerView,
                              RecyclerView.ViewHolder viewHolder,
                              RecyclerView.ViewHolder target) {
            adapter.moveItem(viewHolder.getAdapterPosition(), target.getAdapterPosition());
            return true;
        }

        @Override
        public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
            // Pas d'action au balayage.
        }
    }
}
