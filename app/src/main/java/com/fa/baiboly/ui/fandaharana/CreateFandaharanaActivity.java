package com.fa.baiboly.ui.fandaharana;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.MofonainaRepository;
import com.fa.baiboly.data.fandaharana.FandaharanaService;
import com.fa.baiboly.data.litorjia.LitorjiaRepository;
import com.fa.baiboly.data.litorjia.Program;
import com.fa.baiboly.data.litorjia.ProgramGenerator;
import com.fa.baiboly.data.litorjia.TemplateCatalog;
import com.fa.baiboly.data.perikopa.PerikopaService;
import com.fa.baiboly.databinding.ActivityCreateFandaharanaBinding;
import com.fa.baiboly.models.MofonainaData;
import com.fa.baiboly.models.PerikopaDay;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Écran « Hamorona Fandaharana » en deux étapes :
 * 1. Nom + date (anio, Alahady ho avy, Perikopa ho avy, ou date voafidy)
 * 2. Choix du type en grille (2 colonnes portrait, 4 paysage) — un appui crée directement.
 */
public class CreateFandaharanaActivity extends AppCompatActivity {

    private ActivityCreateFandaharanaBinding binding;
    private final List<Choice> choices = new ArrayList<>();
    private TypeAdapter adapter;
    private String isoDate;
    private boolean creating = false;
    private boolean onStep2 = false;

    private boolean settingName = false;
    private boolean nameEdited = false;
    private String lastAutoName = "";

    private final SimpleDateFormat isoFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
    private static final String MOFONAINA_URL = "https://www.fjkm.mg";

    static final class Choice {
        final String id;
        final String title;
        final String desc;
        final int iconRes;
        Choice(String id, String title, String desc, int iconRes) {
            this.id = id; this.title = title; this.desc = desc; this.iconRes = iconRes;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        super.onCreate(savedInstanceState);
        binding = ActivityCreateFandaharanaBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(false);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        binding.toolbar.setNavigationOnClickListener(v -> {
            if (onStep2) showStep1();
            else finish();
        });

        initNameInput();
        initDateSelection();
        initTypeRecycler();
        showStep1();

        // Default: next Sunday
        binding.chipNextSunday.setChecked(true);
    }

    private void initNameInput() {
        binding.inputName.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (settingName) return;
                String text = s.toString().trim();
                nameEdited = !text.isEmpty() && !text.equals(lastAutoName);
            }
        });
    }

    private void initDateSelection() {
        binding.chipToday.setOnCheckedChangeListener((b, checked) -> {
            if (checked) onDateSelected(new Date());
        });

        binding.chipNextSunday.setOnCheckedChangeListener((b, checked) -> {
            if (checked) onDateSelected(nextSunday());
        });

        binding.chipNextPerikopa.setOnCheckedChangeListener((b, checked) -> {
            if (!checked) return;
            PerikopaDay next = null;
            try {
                next = new PerikopaService(this).getNextPerikopa();
            } catch (Exception ignored) {}
            if (next != null && next.getDate() != null && !next.getDate().isEmpty()) {
                Date d = parseDate(next.getDate());
                onDateSelected(d);
                String nm = next.getName();
                if (nm != null && !nm.isEmpty() && !"Tsy misy perikopa".equals(nm)) {
                    binding.textSelectedDate.setText(nm + " · " + displayDate(d));
                }
            } else {
                // Fallback : next Sunday
                onDateSelected(nextSunday());
                binding.chipGroupDate.setSingleSelection(true);
                binding.chipNextSunday.setChecked(true);
            }
        });

        binding.btnSpecificDate.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            if (isoDate != null) {
                try { c.setTime(isoFmt.parse(isoDate)); } catch (Exception ignored) {}
            }
            new DatePickerDialog(this, (dp, y, m, d) -> {
                c.set(y, m, d);
                binding.chipGroupDate.clearCheck();
                onDateSelected(c.getTime());
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH),
                    c.get(Calendar.DAY_OF_MONTH)).show();
        });

        binding.btnContinue.setOnClickListener(v -> continueToStep2());
    }

    private void onDateSelected(Date date) {
        isoDate = isoFmt.format(date);
        binding.textSelectedDate.setText(displayDate(date));
        autoFillName();
    }

    private Date nextSunday() {
        Calendar cal = Calendar.getInstance();
        int today = cal.get(Calendar.DAY_OF_WEEK);
        int daysToSunday = (Calendar.SUNDAY - today + 7) % 7;
        cal.add(Calendar.DAY_OF_MONTH, daysToSunday);
        return cal.getTime();
    }

    private void autoFillName() {
        if (nameEdited) return;
        String guess = defaultName(isoDate);
        lastAutoName = guess;
        settingName = true;
        binding.inputName.setText(guess);
        binding.inputName.setSelection(guess.length());
        settingName = false;
    }

    private void continueToStep2() {
        if (creating) return;
        if (isoDate == null) {
            onDateSelected(nextSunday());
        }
        String name = textOfName();
        if (name.isEmpty()) {
            Toast.makeText(this, R.string.fd_name, Toast.LENGTH_SHORT).show();
            return;
        }
        showStep2();
    }

    private String textOfName() {
        return binding.inputName.getText() == null
                ? "" : binding.inputName.getText().toString().trim();
    }

    private void showStep1() {
        onStep2 = false;
        binding.step1Container.setVisibility(View.VISIBLE);
        binding.step2Container.setVisibility(View.GONE);
        binding.stepDot1.setBackgroundResource(R.drawable.bg_step_dot_active);
        binding.stepDot2.setBackgroundResource(R.drawable.bg_step_dot_inactive);
    }

    private void showStep2() {
        onStep2 = true;
        binding.step1Container.setVisibility(View.GONE);
        binding.step2Container.setVisibility(View.VISIBLE);
        binding.stepDot1.setBackgroundResource(R.drawable.bg_step_dot_inactive);
        binding.stepDot2.setBackgroundResource(R.drawable.bg_step_dot_active);

        String name = textOfName();
        String dateLabel = isoDate != null ? displayDate(parseDate(isoDate)) : "";
        binding.textStep2Subtitle.setText(dateLabel.isEmpty() ? name : name + " · " + dateLabel);

        binding.recyclerTypes.setLayoutManager(new GridLayoutManager(this, spanCount()));
        buildChoices();
        adapter.notifyDataSetChanged();
    }

    private void initTypeRecycler() {
        binding.recyclerTypes.setLayoutManager(new GridLayoutManager(this, spanCount()));
        adapter = new TypeAdapter();
        binding.recyclerTypes.setAdapter(adapter);
    }

    private int spanCount() {
        // 2 colonnes en portrait, 4 en paysage
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 4 : 2;
    }

    private void buildChoices() {
        choices.clear();
        choices.add(new Choice("tsotra", getString(R.string.fd_type_tsotra),
                getString(R.string.fd_type_tsotra_desc), R.drawable.ic_bible));
        choices.add(new Choice("fianakaviana", getString(R.string.fd_type_fianakaviana),
                getString(R.string.fd_type_fianakaviana_desc), R.drawable.ic_note));

        LitorjiaRepository repo = new LitorjiaRepository(this);
        for (TemplateCatalog.TemplateInfo t : repo.templates()) {
            if (!"litorjia".equals(t.kind)) continue;
            int num = 0;
            try { num = Integer.parseInt(t.id.replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
            String preview = TemplateCatalog.preview(repo.templateTree(t.id));
            choices.add(new Choice(t.id,
                    getString(R.string.fd_type_litorjia, num),
                    getString(R.string.fd_type_litorjia_desc, preview),
                    R.drawable.lit_ic_creed));
        }
    }

    @Override
    public void onBackPressed() {
        if (onStep2) {
            showStep1();
            return;
        }
        super.onBackPressed();
    }

    // =========================================================
    // Adapter des cartes de type (grille adaptative)
    // =========================================================

    class TypeAdapter extends RecyclerView.Adapter<TypeAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_create_type, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Choice c = choices.get(position);
            h.title.setText(c.title);
            h.desc.setText(c.desc);
            h.icon.setImageResource(c.iconRes);
            // Un appui crée directement le fandaharana, sans sélection préalable.
            h.card.setOnClickListener(v -> {
                if (creating) return;
                navigateByType(c.id);
            });
        }

        @Override
        public int getItemCount() { return choices.size(); }

        class VH extends RecyclerView.ViewHolder {
            com.google.android.material.card.MaterialCardView card;
            ImageView icon;
            TextView title, desc;

            VH(View v) {
                super(v);
                card = (com.google.android.material.card.MaterialCardView) v;
                icon = v.findViewById(R.id.typeIcon);
                title = v.findViewById(R.id.typeTitle);
                desc = v.findViewById(R.id.typeDesc);
            }
        }
    }

    private void navigateByType(String typeId) {
        String rawName = textOfName();
        final String name = rawName.isEmpty() ? defaultName(isoDate) : rawName;

        if ("tsotra".equals(typeId)) {
            long id = new FandaharanaService(this).createProgram(name);
            Intent i = new Intent(this, ProgramDetailActivity.class);
            i.putExtra("programId", id);
            i.putExtra("programName", name);
            startActivity(i);
            finish();
        } else if ("fianakaviana".equals(typeId)) {
            creating = true;
            binding.textLoading.setVisibility(View.VISIBLE);
            new Thread(() -> {
                MofonainaData data = null;
                try {
                    MofonainaRepository repo = new MofonainaRepository(getApplicationContext());
                    try { data = repo.getFromCache(); } catch (Exception ignored) {}
                    if (data == null) {
                        try { data = repo.get(MOFONAINA_URL); } catch (Exception ignored) {}
                    }
                } catch (Exception ignored) {}
                final MofonainaData result = data;
                runOnUiThread(() -> {
                    Program p = new ProgramGenerator(CreateFandaharanaActivity.this)
                            .generateFianakaviana(CreateFandaharanaActivity.this,
                                    isoDate, name, result);
                    finishCreation(p);
                });
            }, "fianakaviana-gen").start();
        } else {
            Program p = new ProgramGenerator(this).generate(this, isoDate, typeId, name);
            finishCreation(p);
        }
    }

    private void finishCreation(Program p) {
        creating = false;
        binding.textLoading.setVisibility(View.GONE);
        if (p == null) {
            Toast.makeText(this, R.string.fd_create_failed, Toast.LENGTH_LONG).show();
            return;
        }
        startActivity(ProgramCulteActivity.intent(this, p.id));
        finish();
    }

    private Date parseDate(String iso) {
        try { return isoFmt.parse(iso); } catch (Exception e) { return new Date(); }
    }

    private String defaultName(String iso) {
        try {
            String[] p = iso.split("-");
            int y = Integer.parseInt(p[0]);
            int m = Integer.parseInt(p[1]);
            int d = Integer.parseInt(p[2]);
            Calendar c = Calendar.getInstance();
            c.set(y, m - 1, d);
            String[] months = {"Janoary", "Febroary", "Martsa", "Aprily", "Mey",
                    "Jona", "Jolay", "Aogositra", "Septambra", "Oktobra",
                    "Novambra", "Desambra"};
            String[] dow = {"Alahady", "Alatsinainy", "Talata", "Alaroby",
                    "Alakamisy", "Zoma", "Asabotsy"};
            int idx = c.get(Calendar.DAY_OF_WEEK) - 1;
            return (idx >= 0 && idx < 7 ? dow[idx] : "Fivoriana")
                    + " " + d + " " + months[m - 1];
        } catch (Exception e) {
            return "Fivoriana";
        }
    }

    private String displayDate(Date d) {
        Calendar c = Calendar.getInstance();
        c.setTime(d);
        String[] months = {"Janoary", "Febroary", "Martsa", "Aprily", "Mey",
                "Jona", "Jolay", "Aogositra", "Septambra", "Oktobra",
                "Novambra", "Desambra"};
        return c.get(Calendar.DAY_OF_MONTH) + " " + months[c.get(Calendar.MONTH)]
                + " " + c.get(Calendar.YEAR);
    }
}
