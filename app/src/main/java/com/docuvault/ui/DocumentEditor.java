package com.docuvault.ui;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.docuvault.R;
import com.docuvault.data.database.DocuVaultDatabase;
import com.docuvault.data.entity.Document;
import com.docuvault.data.entity.DocumentCategory;
import com.docuvault.data.entity.FamilyMember;
import com.docuvault.lock.AppLock;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** Full-screen review of a document before it is saved, used for new and existing ones. */
public final class DocumentEditor {
    /** What the form starts with. For a new document, existing is null. */
    public static final class Draft {
        public Document existing;
        public String title = "", category = "Personal", expiryIso = "", notes = "", mime, path;
        public long memberId;
        public boolean suggested;
        public Bitmap preview;
    }

    private final Activity activity;
    private final DocuVaultDatabase database;
    private final List<String> categories = new ArrayList<>();
    private final List<FamilyMember> members;
    private final Draft draft;
    private String category, expiryIso;
    private long memberId;

    private DocumentEditor(Activity activity, List<DocumentCategory> all, List<FamilyMember> members, Draft draft) {
        this.activity = activity;
        this.database = DocuVaultDatabase.getInstance(activity);
        for (DocumentCategory item : all) categories.add(item.name);
        this.members = members;
        this.draft = draft;
        category = draft.category;
        expiryIso = draft.expiryIso;
        memberId = draft.memberId;
        if (!containsIgnoreCase(category)) categories.add(category);
    }

    /** A small picture of the first page, or null. Call off the main thread. */
    public static Bitmap preview(File file, String mime) {
        try {
            if ("application/pdf".equals(mime)) {
                try (ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                     PdfRenderer renderer = new PdfRenderer(descriptor);
                     PdfRenderer.Page page = renderer.openPage(0)) {
                    int width = 1400, height = Math.max(1, Math.min(3000, width * page.getHeight() / page.getWidth()));
                    Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(android.graphics.Color.WHITE);
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    return bitmap;
                }
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 2000) options.inSampleSize *= 2;
            options.inJustDecodeBounds = false;
            return upright(BitmapFactory.decodeFile(file.getAbsolutePath(), options), file);
        } catch (Exception | OutOfMemoryError error) {
            return null;
        }
    }

    /** Camera photos are often stored sideways, with the rotation noted separately. */
    private static Bitmap upright(Bitmap bitmap, File file) throws java.io.IOException {
        int orientation = new android.media.ExifInterface(file.getAbsolutePath())
                .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
        int degrees = orientation == android.media.ExifInterface.ORIENTATION_ROTATE_90 ? 90
                : orientation == android.media.ExifInterface.ORIENTATION_ROTATE_180 ? 180
                : orientation == android.media.ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        if (bitmap == null || degrees == 0) return bitmap;
        android.graphics.Matrix matrix = new android.graphics.Matrix();
        matrix.postRotate(degrees);
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
    }

    public static void show(Activity activity, List<DocumentCategory> categories, List<FamilyMember> members,
                            Draft draft, Runnable onSaved) {
        new DocumentEditor(activity, categories, members, draft).open(onSaved);
    }

    private void open(Runnable onSaved) {
        boolean isNew = draft.existing == null;
        Dialog dialog = new Dialog(activity, R.style.Theme_DocuVault);
        LinearLayout root = Ui.column(activity);
        root.setBackgroundColor(Ui.color(activity, R.color.canvas));

        LinearLayout bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(8), dp(16), dp(4));
        MaterialButton close = new MaterialButton(activity, null, com.google.android.material.R.attr.borderlessButtonStyle);
        close.setIconResource(R.drawable.ic_arrow_back);
        close.setContentDescription("Cancel");
        bar.addView(close, new LinearLayout.LayoutParams(dp(52), dp(48)));
        bar.addView(Ui.text(activity, isNew ? "Review and save" : "Edit document", 20, true, R.color.ink));
        root.addView(bar);

        LinearLayout form = Ui.column(activity);
        form.setPadding(dp(20), dp(4), dp(20), dp(16));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        if (draft.preview != null) {
            ImageView image = new ImageView(activity);
            image.setImageBitmap(draft.preview);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setBackgroundResource(R.drawable.search_box);
            image.setPadding(dp(8), dp(8), dp(8), dp(8));
            image.setContentDescription("Preview of the first page");
            form.addView(image, new LinearLayout.LayoutParams(-1, dp(160)));
        }

        TextInputEditText title = input(form, "Document name", draft.title,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (draft.suggested) hint(form, "Suggested from the document. Please check.");

        label(form, "Category");
        ChipGroup categoryGroup = new ChipGroup(activity);
        form.addView(categoryGroup);
        fillCategories(categoryGroup);

        label(form, "Belongs to");
        ChipGroup memberGroup = new ChipGroup(activity);
        form.addView(memberGroup);
        fillMembers(memberGroup);

        label(form, "Expiry date (optional)");
        LinearLayout dateRow = new LinearLayout(activity);
        dateRow.setGravity(Gravity.CENTER_VERTICAL);
        Chip date = Ui.chip(activity, "", false);
        Chip clear = Ui.chip(activity, "Clear", false);
        dateRow.addView(date);
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(-2, -2);
        clearParams.leftMargin = dp(8);
        dateRow.addView(clear, clearParams);
        form.addView(dateRow);
        TextView dateHint = hint(form, "");
        Runnable showDate = () -> {
            date.setText(expiryIso.isEmpty() ? "Choose date" : display(expiryIso));
            clear.setVisibility(expiryIso.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
            dateHint.setText(expiryIso.isEmpty() ? "Add a date to be reminded before it expires."
                    : "We'll remind you before this date.");
        };
        showDate.run();
        date.setOnClickListener(v -> {
            Calendar calendar = Calendar.getInstance();
            try { if (!expiryIso.isEmpty()) calendar.setTime(new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(expiryIso)); }
            catch (ParseException ignored) { }
            new DatePickerDialog(activity, (picker, year, month, day) -> {
                expiryIso = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day);
                showDate.run();
            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show();
        });
        clear.setOnClickListener(v -> { expiryIso = ""; showDate.run(); });

        TextInputEditText notes = input(form, "Notes and scanned text (searchable)", draft.notes,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        notes.setMaxLines(5);

        MaterialButton save = Ui.primaryButton(activity, isNew ? "Save document" : "Save changes");
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-1, -2);
        saveParams.setMargins(dp(20), dp(8), dp(20), dp(12));
        root.addView(save, saveParams);

        Runnable cancel = () -> {
            if (!isNew) { dialog.dismiss(); return; }
            new MaterialAlertDialogBuilder(activity).setTitle("Discard this document?")
                    .setMessage("It has not been saved yet.")
                    .setNegativeButton("Keep editing", null)
                    .setPositiveButton("Discard", (d, w) -> {
                        new File(activity.getFilesDir(), draft.path).delete();
                        dialog.dismiss();
                    }).show();
        };
        close.setOnClickListener(v -> cancel.run());
        dialog.setOnKeyListener((d, key, event) -> {
            if (key != KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == KeyEvent.ACTION_UP) cancel.run();
            return true;
        });

        save.setOnClickListener(v -> {
            String name = title.getText() == null ? "" : title.getText().toString().trim();
            if (name.isEmpty()) {
                title.setError("Enter a name");
                title.requestFocus();
                return;
            }
            String note = notes.getText() == null ? "" : notes.getText().toString().trim();
            if (isNew) {
                Document created = new Document(name, category, memberId, draft.mime, draft.path, expiryIso,
                        note, false, System.currentTimeMillis());
                DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> {
                    // A suggested category may not be in the list yet.
                    if (database.documentCategoryDao().countName(created.category) == 0)
                        database.documentCategoryDao().insert(new DocumentCategory(created.category));
                    database.documentDao().insert(created);
                });
            } else {
                Document existing = draft.existing;
                existing.title = name;
                existing.category = category;
                existing.familyMemberId = memberId;
                existing.expiryDate = expiryIso;
                existing.notes = note;
                DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> database.documentDao().update(existing));
            }
            dialog.dismiss();
            onSaved.run();
        });

        dialog.setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        if (dialog.getWindow() != null) {
            WindowCompat.setDecorFitsSystemWindows(dialog.getWindow(), false);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        if (dialog.getWindow() != null && AppLock.isEnabled(activity))
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        if (dialog.getWindow() != null)
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private void fillCategories(ChipGroup group) {
        group.removeAllViews();
        for (String name : categories) {
            Chip chip = Ui.chip(activity, name, name.equalsIgnoreCase(category));
            chip.setOnClickListener(v -> { category = name; fillCategories(group); });
            group.addView(chip);
        }
        Chip add = Ui.chip(activity, "+ New", false);
        add.setOnClickListener(v -> {
            EditText name = new EditText(activity);
            name.setHint("Category name");
            name.setSingleLine(true);
            new MaterialAlertDialogBuilder(activity).setTitle("New category").setView(name)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Add", (d, w) -> {
                        String value = name.getText().toString().trim();
                        if (value.isEmpty()) return;
                        if (!containsIgnoreCase(value)) {
                            categories.add(value);
                            DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> {
                                if (database.documentCategoryDao().countName(value) == 0)
                                    database.documentCategoryDao().insert(new DocumentCategory(value));
                            });
                        }
                        for (String existing : categories) if (existing.equalsIgnoreCase(value)) category = existing;
                        fillCategories(group);
                    }).show();
        });
        group.addView(add);
    }

    private void fillMembers(ChipGroup group) {
        group.removeAllViews();
        for (FamilyMember member : members) {
            Chip chip = Ui.chip(activity, member.name, member.id == memberId);
            chip.setOnClickListener(v -> { memberId = member.id; fillMembers(group); });
            group.addView(chip);
        }
    }

    private boolean containsIgnoreCase(String value) {
        for (String name : categories) if (name.equalsIgnoreCase(value)) return true;
        return false;
    }

    private TextInputEditText input(LinearLayout form, String label, String value, int type) {
        TextInputLayout layout = new TextInputLayout(activity);
        layout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        layout.setHint(label);
        TextInputEditText edit = new TextInputEditText(layout.getContext());
        edit.setInputType(type);
        edit.setText(value);
        layout.addView(edit, new LinearLayout.LayoutParams(-1, -2));
        form.addView(layout, Ui.below(activity, 14));
        return edit;
    }

    private void label(LinearLayout form, String value) {
        form.addView(Ui.text(activity, value, 14, true, R.color.muted), Ui.below(activity, 16));
    }

    private TextView hint(LinearLayout form, String value) {
        TextView view = Ui.text(activity, value, 13, false, R.color.teal);
        form.addView(view, Ui.below(activity, 4));
        return view;
    }

    private static String display(String iso) {
        try { return new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)); }
        catch (ParseException error) { return iso; }
    }

    private int dp(int value) { return Ui.dp(activity, value); }
}
