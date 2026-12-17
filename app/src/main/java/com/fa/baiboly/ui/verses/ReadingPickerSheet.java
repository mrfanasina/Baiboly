package com.fa.baiboly.ui.verses;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fa.baiboly.R;
import com.fa.baiboly.data.bible.BibleService;
import com.fa.baiboly.models.Book;
import com.fa.baiboly.models.Chapter;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.ArrayList;
import java.util.List;

/**
 * Sélecteur livre / chapitre du lecteur (VersesActivity).
 *
 * S'ouvre directement sur les chapitres du livre actuellement lu, avec le
 * chapitre courant mis en évidence. Le bouton retour remonte à la liste des
 * livres pour en choisir un autre. Le résultat est renvoyé via
 * l'API FragmentResult (survit à une recréation).
 */
public class ReadingPickerSheet extends BottomSheetDialogFragment {

    public static final String REQUEST_KEY = "reading_picker_result";
    public static final String RESULT_BOOK_ID = "bookId";
    public static final String RESULT_CHAPTER = "chapter";

    private static final String ARG_BOOK_ID = "arg_book_id";
    private static final String ARG_CHAPTER = "arg_chapter";

    private static final int STEP_BOOKS = 0;
    private static final int STEP_CHAPTERS = 1;

    private BibleService bibleService;
    private TextView tvTitle;
    private ImageButton btnBack;
    private RecyclerView recycler;

    private int initialBookId;
    private int initialChapter;

    private Book currentBook;
    private int step = STEP_BOOKS;

    public static void show(FragmentManager fm, int bookId, int chapter) {
        ReadingPickerSheet sheet = new ReadingPickerSheet();
        Bundle args = new Bundle();
        args.putInt(ARG_BOOK_ID, bookId);
        args.putInt(ARG_CHAPTER, chapter);
        sheet.setArguments(args);
        sheet.show(fm, "reading_picker");
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_bible_picker, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        bibleService = new BibleService(requireContext());

        tvTitle = view.findViewById(R.id.tvTitle);
        btnBack = view.findViewById(R.id.btnBack);
        recycler = view.findViewById(R.id.recyclerPicker);

        // Contrôles de sélection de versets inutiles pour ce sélecteur.
        view.findViewById(R.id.tvSelection).setVisibility(View.GONE);
        view.findViewById(R.id.btnFullChapter).setVisibility(View.GONE);
        view.findViewById(R.id.btnConfirm).setVisibility(View.GONE);

        view.findViewById(R.id.btnCancel).setOnClickListener(v -> dismiss());
        btnBack.setOnClickListener(v -> showBooks());
        recycler.setLayoutManager(new GridLayoutManager(requireContext(), 4));

        if (getArguments() != null) {
            initialBookId = getArguments().getInt(ARG_BOOK_ID, -1);
            initialChapter = getArguments().getInt(ARG_CHAPTER, -1);
        }

        Book book = initialBookId > 0
                ? bibleService.getBookById(initialBookId)
                : null;

        if (book != null) {
            // On garde le livre déjà ouvert : ses chapitres sont proposés
            // immédiatement, le retour permet de changer de livre.
            showChapters(book);
        } else {
            showBooks();
        }
    }

    private void showBooks() {
        step = STEP_BOOKS;
        updateChrome();

        final List<Book> books = new ArrayList<>(
                bibleService.getAllBooksOrdered());
        recycler.setLayoutManager(new GridLayoutManager(requireContext(), 4));

        recycler.setAdapter(new RecyclerView.Adapter<CellVH>() {
            @NonNull
            @Override
            public CellVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                View v = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_picker_cell, parent, false);
                return new CellVH(v);
            }

            @Override
            public void onBindViewHolder(@NonNull CellVH holder, int position) {
                Book b = books.get(position);
                boolean selected = currentBook != null
                        && currentBook.getId() == b.getId();
                holder.text.setText(b.getShortName());
                bindSelection(holder, selected);
                holder.itemView.setOnClickListener(v -> showChapters(b));
            }

            @Override
            public int getItemCount() {
                return books.size();
            }
        });
    }

    private void showChapters(Book book) {
        step = STEP_CHAPTERS;
        currentBook = book;
        updateChrome();

        final List<Chapter> chapters = bibleService.getChapters(book.getId());
        final int highlightChapter = book.getId() == initialBookId
                ? initialChapter : -1;

        GridLayoutManager manager = new GridLayoutManager(requireContext(), 4);
        recycler.setLayoutManager(manager);

        recycler.setAdapter(new RecyclerView.Adapter<CellVH>() {
            @NonNull
            @Override
            public CellVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                View v = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_picker_cell, parent, false);
                return new CellVH(v);
            }

            @Override
            public void onBindViewHolder(@NonNull CellVH holder, int position) {
                Chapter c = chapters.get(position);
                boolean selected = c.getChapterNumber() == highlightChapter;
                holder.text.setText(String.valueOf(c.getChapterNumber()));
                bindSelection(holder, selected);
                holder.itemView.setOnClickListener(v -> deliver(book, c));
            }

            @Override
            public int getItemCount() {
                return chapters.size();
            }
        });

        // Amène le chapitre courant à l'écran (ex. Psaume 119).
        if (highlightChapter != -1) {
            int index = -1;
            for (int i = 0; i < chapters.size(); i++) {
                if (chapters.get(i).getChapterNumber() == highlightChapter) {
                    index = i;
                    break;
                }
            }
            if (index >= 0) {
                final int target = Math.max(0, index - 1);
                recycler.post(() -> manager.scrollToPositionWithOffset(target, 0));
            }
        }

        btnBack.setVisibility(View.VISIBLE);
    }

    private void updateChrome() {
        if (step == STEP_CHAPTERS && currentBook != null) {
            tvTitle.setText(currentBook.getLongName());
            btnBack.setVisibility(View.VISIBLE);
        } else {
            tvTitle.setText(R.string.bible_picker_safidy_bibilia);
            btnBack.setVisibility(View.INVISIBLE);
        }
    }

    private static void bindSelection(CellVH holder, boolean selected) {
        holder.text.setBackgroundResource(selected
                ? R.drawable.bg_selected_item
                : R.drawable.bg_picker_cell);
        holder.text.setTextColor(selected
                ? Color.WHITE : holder.defaultTextColor());
    }

    private void deliver(Book book, Chapter chapter) {
        Bundle result = new Bundle();
        result.putInt(RESULT_BOOK_ID, book.getId());
        result.putInt(RESULT_CHAPTER, chapter.getChapterNumber());
        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
        dismiss();
    }

    static class CellVH extends RecyclerView.ViewHolder {
        TextView text;
        private final int defaultTextColor;

        CellVH(View v) {
            super(v);
            text = v.findViewById(R.id.cellText);
            defaultTextColor = text.getCurrentTextColor();
        }

        int defaultTextColor() {
            return defaultTextColor;
        }
    }
}
