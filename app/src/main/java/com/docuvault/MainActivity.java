package com.docuvault;

import android.app.AlarmManager;
import android.app.DatePickerDialog;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.provider.Settings;
import android.content.ClipData;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import com.docuvault.data.dao.DocumentDao;
import com.docuvault.data.database.DocuVaultDatabase;
import com.docuvault.data.entity.Document;
import com.docuvault.data.entity.DocumentCategory;
import com.docuvault.data.entity.FamilyMember;
import com.docuvault.data.entity.Product;
import com.docuvault.data.entity.Reminder;
import com.docuvault.storage.DocumentStorage;
import com.docuvault.viewmodel.FamilyMemberViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Main host for the offline-first DocuVault screens and actions. */
public class MainActivity extends AppCompatActivity {
    private static final int PICK_DOCUMENT = 40;
    private static final int CAPTURE_DOCUMENT = 41;
    private static final int CROP_DOCUMENT = 42;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private DocuVaultDatabase database;
    private FamilyMemberViewModel familyViewModel;
    private List<FamilyMember> familyMembers = new ArrayList<>();
    private List<Document> documents = new ArrayList<>();
    private List<Product> products = new ArrayList<>();
    private List<Reminder> reminders = new ArrayList<>();
    private List<DocumentCategory> categories = new ArrayList<>();
    private String selectedCategory = "All";
    private long selectedMemberId;
    private MaterialButton memberButton;
    private FrameLayout contentContainer;
    private ScrollView homeScroll;
    private View currentScreen;
    private EditText documentSearch;
    private Uri cameraOutputUri;
    private String cameraRelativePath;
    private boolean documentsLoaded,productsLoaded,remindersLoaded;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppCompatDelegate.setDefaultNightMode(getPreferences(MODE_PRIVATE).getInt("night_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
        setContentView(R.layout.activity_main);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.appRoot), (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        database = DocuVaultDatabase.getInstance(getApplicationContext());
        familyViewModel = new ViewModelProvider(this).get(FamilyMemberViewModel.class);
        memberButton = findViewById(R.id.memberButton);
        contentContainer = findViewById(R.id.contentContainer);
        homeScroll = findViewById(R.id.homeScroll);
        selectedMemberId = getPreferences(MODE_PRIVATE).getLong("selected_member_id", 0L);
        familyViewModel.getMembers().observe(this, members -> {
            familyMembers = members == null ? new ArrayList<>() : members;
            updateMemberLabel();
            if (currentScreen != null && currentScreen.getTag() != null && currentScreen.getTag().equals("documents")) renderDocuments();
        });
        database.documentDao().observeAll().observe(this, value -> {
            documents = value == null ? new ArrayList<>() : value;
            documentsLoaded=true;rescheduleAlarmsAfterLoad();
            updateDashboardCounts();
            if (isScreen("documents")) renderDocuments();
            if (isScreen("home")) renderHomeRecent();
        });
        database.productDao().observeAll().observe(this, value -> {
            products = value == null ? new ArrayList<>() : value;
            productsLoaded=true;rescheduleAlarmsAfterLoad();
            updateDashboardCounts();
            if (isScreen("warranties")) renderWarranties();
        });
        database.reminderDao().observeAll().observe(this, value -> {
            reminders = value == null ? new ArrayList<>() : value;
            remindersLoaded=true;rescheduleAlarmsAfterLoad();
            if (isScreen("reminders")) renderReminders();
            if (isScreen("home")) renderHomeReminders();
        });
        database.documentCategoryDao().observeAll().observe(this,value->{categories=value==null?new ArrayList<>():value;if(isScreen("documents"))renderDocuments();if(isScreen("settings"))renderSettings();});
        memberButton.setOnClickListener(view -> showFamilyPicker());
        findViewById(R.id.addDocumentCard).setOnClickListener(view -> chooseDocument());
        findViewById(R.id.scanDocumentCard).setOnClickListener(view -> scanDocument());
        findViewById(R.id.viewAllReminders).setOnClickListener(view -> navigate(R.id.nav_reminders));
        findViewById(R.id.documentStatCard).setOnClickListener(view -> navigate(R.id.nav_documents));
        findViewById(R.id.warrantyStatCard).setOnClickListener(view -> navigate(R.id.nav_warranties));
        findViewById(R.id.homeReminderCard).setOnClickListener(view -> navigate(R.id.nav_reminders));
        findViewById(R.id.homeRecentCard).setOnClickListener(view -> navigate(R.id.nav_documents));
        BottomNavigationView navigation = findViewById(R.id.bottomNavigation);
        navigation.setOnItemSelectedListener(item -> { navigate(item.getItemId()); return true; });
        navigation.setSelectedItemId(R.id.nav_home);
    }

    private boolean isScreen(String name) { return currentScreen != null && name.equals(currentScreen.getTag()); }

    private void navigate(int id) {
        if (id == R.id.nav_home) { showHome(); return; }
        if (currentScreen != null) contentContainer.removeView(currentScreen);
        homeScroll.setVisibility(View.GONE);
        if (id == R.id.nav_documents) { renderDocuments(); return; }
        if (id == R.id.nav_warranties) { renderWarranties(); return; }
        if (id == R.id.nav_reminders) { renderReminders(); return; }
        renderSettings();
    }

    private void showHome() {
        if (currentScreen != null) contentContainer.removeView(currentScreen);
        currentScreen = null;
        homeScroll.setVisibility(View.VISIBLE);
        renderHomeRecent();
        renderHomeReminders();
    }

    private ScrollView section(String tag, String title, String description) {
        ScrollView scroll = new ScrollView(this);
        scroll.setTag(tag);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        page.setPadding(pad, dp(22), pad, dp(30));
        scroll.addView(page);
        TextView heading = text(title, 27, true, R.color.ink);
        page.addView(heading);
        TextView sub = text(description, 14, false, R.color.muted);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(6);
        page.addView(sub, subLp);
        currentScreen = scroll;
        contentContainer.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        return scroll;
    }

    private LinearLayout pageOf(ScrollView scroll) { return (LinearLayout) scroll.getChildAt(0); }

    private void renderDocuments() {
        if (currentScreen != null) contentContainer.removeView(currentScreen);
        ScrollView scroll = section("documents", "Documents", "Your important files, stored on this device.");
        LinearLayout page = pageOf(scroll);
        LinearLayout actions = horizontal();
        MaterialButton add = button("Add document");
        add.setIcon(ContextCompat.getDrawable(this, R.drawable.ic_add));
        add.setIconSize(dp(18)); add.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START); add.setIconPadding(dp(6)); add.setTextSize(12); add.setMaxLines(1); add.setPadding(dp(5),0,dp(5),0); add.setInsetTop(0); add.setInsetBottom(0);
        add.setOnClickListener(v -> chooseDocument());
        actions.addView(add, new LinearLayout.LayoutParams(0, -2, 1));
        MaterialButton scan = button("Scan");
        scan.setOnClickListener(v -> scanDocument());
        LinearLayout.LayoutParams scanLp = new LinearLayout.LayoutParams(0, -2, 1);
        scanLp.leftMargin = dp(8);
        actions.addView(scan, scanLp);
        addSpace(page, 18);
        page.addView(actions);
        MaterialButton shareMultiple = smallButton("Share selected documents");
        shareMultiple.setOnClickListener(v -> chooseDocumentsToShare());
        LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(-1, -2); shareLp.topMargin = dp(6); page.addView(shareMultiple, shareLp);
        documentSearch = new EditText(this);
        documentSearch.setSingleLine(true);
        documentSearch.setHint("Search documents");
        documentSearch.setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_menu_search, 0, 0, 0);
        documentSearch.setPadding(dp(14), 0, dp(14), 0);
        documentSearch.setBackgroundResource(R.drawable.search_box);
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(-1, dp(52));
        searchLp.topMargin = dp(14);
        page.addView(documentSearch, searchLp);
        android.widget.HorizontalScrollView categoryScroll=new android.widget.HorizontalScrollView(this);
        categoryScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout categoryStrip=new LinearLayout(this);categoryStrip.setGravity(Gravity.CENTER_VERTICAL);categoryStrip.setOrientation(LinearLayout.HORIZONTAL);
        categoryScroll.addView(categoryStrip,new android.widget.HorizontalScrollView.LayoutParams(-2,dp(56)));
        LinearLayout.LayoutParams categoryLp=new LinearLayout.LayoutParams(-1,dp(60));categoryLp.topMargin=dp(5);page.addView(categoryScroll,categoryLp);
        addCategoryChip(categoryStrip,"All");for(DocumentCategory category:categories)addCategoryChip(categoryStrip,category.name);
        if(categories.size()>2){TextView swipeHint=text("→",19,true,R.color.muted);swipeHint.setGravity(Gravity.CENTER);swipeHint.setPadding(dp(8),0,dp(2),0);categoryStrip.addView(swipeHint,new LinearLayout.LayoutParams(dp(32),dp(42)));}
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        page.addView(list);
        documentSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int before, int count) { fillDocuments(list, s.toString()); }
            @Override public void afterTextChanged(Editable e) { }
        });
        fillDocuments(list, "");
    }

    private void fillDocuments(LinearLayout list, String query) {
        list.removeAllViews();
        int shown = 0;
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (Document doc : documents) {
            if (selectedMemberId != 0 && doc.familyMemberId != selectedMemberId) continue;
            if(!"All".equals(selectedCategory)&&!selectedCategory.equalsIgnoreCase(doc.category))continue;
            String value = (doc.title + " " + doc.category + " " + (doc.notes == null ? "" : doc.notes)).toLowerCase(Locale.ROOT);
            if (!value.contains(q)) continue;
            list.addView(documentRow(doc)); shown++;
        }
        if (shown == 0) list.addView(emptyState(q.isEmpty() ? "No documents yet" : "No matching documents", "Add a PDF or image to keep it safely on this device."));
    }

    private void addCategoryChip(LinearLayout row,String name){
        MaterialButton chip=new MaterialButton(this,null,com.google.android.material.R.attr.borderlessButtonStyle);
        chip.setText(name);chip.setTextSize(12);chip.setAllCaps(false);chip.setIcon(ContextCompat.getDrawable(this,categoryIcon(name)));chip.setIconSize(dp(17));chip.setIconPadding(dp(5));
        if(name.equalsIgnoreCase(selectedCategory)){chip.setTextColor(ContextCompat.getColor(this,R.color.surface));chip.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.navy)));}
        else chip.setTextColor(ContextCompat.getColor(this,R.color.ink));
        chip.setIconTint(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,name.equalsIgnoreCase(selectedCategory)?R.color.surface:R.color.icon_foreground)));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(42));lp.rightMargin=dp(5);row.addView(chip,lp);
        chip.setOnClickListener(v->{selectedCategory=name;if(isScreen("documents"))renderDocuments();});
    }
    private int categoryIcon(String name){String n=name.toLowerCase(Locale.ROOT);if(n.equals("all"))return R.drawable.ic_document;if(n.contains("personal"))return R.drawable.ic_member;if(n.contains("bike")||n.contains("vehicle")||n.contains("car"))return R.drawable.ic_warranty;if(n.contains("mark")||n.contains("school")||n.contains("education"))return R.drawable.ic_document;return R.drawable.ic_folder;}

    private View documentRow(Document doc) {
        MaterialCardView card = card();
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(14), dp(10), dp(8), dp(10));
        ImageView icon = new ImageView(this);
        icon.setImageResource(categoryIcon(doc.category));
        icon.setImageTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.icon_foreground)));
        icon.setBackgroundResource(R.drawable.bg_icon_blue);
        icon.setPadding(dp(9), dp(9), dp(9), dp(9));
        box.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL);
        info.addView(text(doc.title, 15, true, R.color.ink));
        info.addView(text(doc.category + (doc.expiryDate == null || doc.expiryDate.isEmpty() ? "" : " · Expires " + displayDate(doc.expiryDate)), 12, false, R.color.muted));
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(0, -2, 1);
        infoLp.leftMargin = dp(12); box.addView(info, infoLp);
        MaterialButton more = new MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle);
        more.setText("•••"); more.setMinWidth(dp(40)); more.setOnClickListener(v -> showDocumentActions(doc));
        box.addView(more);
        card.addView(box);
        card.setOnClickListener(v -> openDocument(doc));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10);
        card.setLayoutParams(lp);
        return card;
    }

    private void showDocumentActions(Document doc) {
        String[] actions = {"Open", "Share", doc.favorite ? "Remove favourite" : "Add to favourites", "Edit details", "Delete"};
        new MaterialAlertDialogBuilder(this).setTitle(doc.title).setItems(actions, (d, which) -> {
            if (which == 0) openDocument(doc);
            else if (which == 1) shareDocument(doc);
            else if (which == 2) DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> database.documentDao().setFavorite(doc.id, !doc.favorite));
            else if (which == 3) editDocument(doc);
            else confirmDeleteDocument(doc);
        }).show();
    }

    private void chooseDocument() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*"});
        try { startActivityForResult(intent, PICK_DOCUMENT); }
        catch (Exception error) { toast("Could not open files. Please try again."); }
    }

    private void scanDocument() {
        try {
            File directory = new File(getFilesDir(), "documents");
            if (!directory.exists() && !directory.mkdirs()) throw new IllegalStateException();
            File image = File.createTempFile("scan_", ".jpg", directory);
            cameraRelativePath = "documents/" + image.getName();
            cameraOutputUri = DocumentStorage.shareUri(this, image);
            Intent camera = new Intent("android.media.action.IMAGE_CAPTURE");
            camera.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, cameraOutputUri);
            camera.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(camera, CAPTURE_DOCUMENT);
        } catch (Exception error) { toast("Could not start the camera."); }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CROP_DOCUMENT && resultCode == RESULT_OK && data != null) {
            String path=data.getStringExtra("path"), mime=data.getStringExtra("mime");
            if(path!=null&&mime!=null){if(cameraRelativePath!=null)new File(getFilesDir(),cameraRelativePath).delete();cameraRelativePath=null;reviewOcrThenEdit("Scanned document",mime,path);}
        } else if(requestCode==CROP_DOCUMENT){
            if(cameraRelativePath!=null)new File(getFilesDir(),cameraRelativePath).delete();cameraRelativePath=null;
        } else if (requestCode == PICK_DOCUMENT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            String mime = getContentResolver().getType(uri);
            if (mime == null || !(mime.equals("application/pdf") || mime.startsWith("image/"))) { toast("Choose a PDF or image file."); return; }
            String name = displayName(uri);
            io.execute(() -> {
                try {
                    String path = DocumentStorage.importFile(this, uri, mime);
                    runOnUiThread(() -> reviewOcrThenEdit(name, mime, path));
                } catch (Exception error) { runOnUiThread(() -> toast("Could not save that file. Check available storage and try again.")); }
            });
        } else if (requestCode == CAPTURE_DOCUMENT) {
            if (resultCode == RESULT_OK && cameraRelativePath != null) {
                startActivityForResult(new Intent(this,CropActivity.class).putExtra("path",cameraRelativePath),CROP_DOCUMENT);
            }
            else if (cameraRelativePath != null) { new File(getFilesDir(), cameraRelativePath).delete(); cameraRelativePath = null; }
        }
    }

    private String displayName(Uri uri) {
        try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) return cursor.getString(index);
            }
        } catch (Exception ignored) { }
        return "Document";
    }

    private void reviewOcrThenEdit(String name, String mime, String path) {
        if (!mime.startsWith("image/")) { showDocumentEditor(null, name, mime, path, ""); return; }
        try {
            InputImage image = InputImage.fromFilePath(this, Uri.fromFile(new File(getFilesDir(), path)));
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
                    .addOnSuccessListener(result -> showDocumentEditor(null, name, mime, path, result.getText()))
                    .addOnFailureListener(error -> showDocumentEditor(null, name, mime, path, ""));
        } catch (Exception error) { showDocumentEditor(null, name, mime, path, ""); }
    }

    private void showDocumentEditor(Document existing, String importedName, String mime, String path) {
        showDocumentEditor(existing, importedName, mime, path, "");
    }

    private void showDocumentEditor(Document existing, String importedName, String mime, String path, String recognizedText) {
        LinearLayout form = form();
        EditText title = field("Document name", existing == null ? removeExtension(importedName) : existing.title);
        EditText category = field("Category", existing == null ? "Personal" : existing.category);
        category.setFocusable(false);category.setOnClickListener(v->chooseDocumentCategory(category));
        EditText expiry = field("Expiry date (DD/MM/YYYY, optional)", existing == null ? "" : displayDate(safe(existing.expiryDate)));
        expiry.setFocusable(false); expiry.setOnClickListener(v -> showDatePicker(expiry));
        EditText notes = field("Check extracted text or add notes", existing == null ? recognizedText : safe(existing.notes));
        notes.setSingleLine(false); notes.setMinLines(2); notes.setMaxLines(5); notes.setGravity(Gravity.TOP | Gravity.START);
        form.addView(title); form.addView(category); form.addView(expiry); form.addView(notes);
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this).setTitle(existing == null ? "Document details" : "Edit document")
                .setView(form).setNegativeButton("Cancel", (d, w) -> { if (existing == null) new File(getFilesDir(), path).delete(); })
                .setPositiveButton("Save", null);
        androidx.appcompat.app.AlertDialog alert = dialog.create();
        alert.setOnShowListener(v -> alert.getButton(-1).setOnClickListener(button -> {
            String cleanTitle = title.getText().toString().trim();
            String dateInput = expiry.getText().toString().trim();
            if (cleanTitle.isEmpty()) { title.setError("Enter a name"); return; }
            if (!dateInput.isEmpty() && !validDate(toIsoDate(dateInput))) { expiry.setError("Choose a valid date"); return; }
            String date = dateInput.isEmpty() ? "" : toIsoDate(dateInput);
            if (existing == null) {
                Document created = new Document(cleanTitle, fallback(category.getText().toString(), "Other"), assignedMemberId(), mime, path, date, notes.getText().toString().trim(), false, System.currentTimeMillis());
                DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> {
                    long id = database.documentDao().insert(created);
                    if (!date.isEmpty()) scheduleExpiryReminders("Document expires: " + cleanTitle, date, 200000 + (int) id * 10);
                });
                requestNotificationPermission();
            } else {
                existing.title = cleanTitle; existing.category = fallback(category.getText().toString(), "Other");
                existing.expiryDate = date; existing.notes = notes.getText().toString().trim();
                DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> database.documentDao().update(existing));
            }
            alert.dismiss(); toast("Document saved on this device.");
        }));
        alert.show();
    }

    private void editDocument(Document doc) { showDocumentEditor(doc, doc.title, doc.mimeType, doc.relativePath); }

    private void openDocument(Document doc) {
        try {
            DocumentStorage.resolve(this, doc.relativePath);
            startActivity(new Intent(this,DocumentPreviewActivity.class).putExtra("path",doc.relativePath).putExtra("mime",doc.mimeType).putExtra("title",doc.title));
        } catch (Exception error) { toast("This document is missing from this device."); }
    }

    private void shareDocument(Document doc) {
        try {
            File file = DocumentStorage.resolve(this, doc.relativePath);
            Uri uri = DocumentStorage.shareUri(this, file);
            Intent send = new Intent(Intent.ACTION_SEND).setType(doc.mimeType).putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_TEXT, doc.title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Share document"));
        } catch (Exception error) { toast("Could not share this document. The file may be missing."); }
    }

    private void shareProductDetails(Product product) {
        String summary="Product: "+product.name
                +(product.brand==null||product.brand.isEmpty()?"":"\nBrand: "+product.brand)
                +(product.model==null||product.model.isEmpty()?"":"\nModel: "+product.model)
                +(product.purchaseDate==null||product.purchaseDate.isEmpty()?"":"\nPurchase date: "+displayDate(product.purchaseDate))
                +(product.warrantyExpiry==null||product.warrantyExpiry.isEmpty()?"":"\nWarranty expires: "+displayDate(product.warrantyExpiry)+" at "+formatTime(product.warrantyReminderTime));
        Intent send=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,summary);
        startActivity(Intent.createChooser(send,"Share product details"));
    }

    private void showProductActions(Product product){
        new MaterialAlertDialogBuilder(this).setTitle(product.name)
                .setItems(new String[]{"View details","Edit product","Share details","Delete product"},(d,which)->{
                    if(which==0){String msg=(product.brand==null?"":product.brand+"\n")+(product.model==null?"":"Model: "+product.model+"\n")+(product.purchaseDate==null?"":"Purchased: "+displayDate(product.purchaseDate)+"\n")+(product.warrantyExpiry==null?"Warranty expiry date not added":"Warranty "+warrantyStatus(product.warrantyExpiry)+"\nExpires: "+displayDate(product.warrantyExpiry)+" at "+formatTime(product.warrantyReminderTime));new MaterialAlertDialogBuilder(this).setTitle(product.name).setMessage(msg).setPositiveButton("Done",null).show();}
                    else if(which==1)showProductDialog(product);
                    else if(which==2)shareProductDetails(product);
                    else new MaterialAlertDialogBuilder(this).setTitle("Delete product?").setMessage("Remove "+product.name+" and its warranty details?").setNegativeButton("Cancel",null).setPositiveButton("Delete",(x,y)->DocuVaultDatabase.DATABASE_EXECUTOR.execute(()->database.productDao().delete(product.id))).show();
                }).show();
    }

    private void chooseDocumentsToShare() {
        List<Document> available=new ArrayList<>();
        for(Document doc:documents)if(selectedMemberId==0||doc.familyMemberId==selectedMemberId)available.add(doc);
        if(available.isEmpty()){toast("Add a document before sharing.");return;}
        String[] labels=new String[available.size()];boolean[] checked=new boolean[available.size()];
        for(int i=0;i<available.size();i++)labels[i]=available.get(i).title;
        new MaterialAlertDialogBuilder(this).setTitle("Choose documents to share")
                .setMultiChoiceItems(labels,checked,(dialog,which,isChecked)->checked[which]=isChecked)
                .setNegativeButton("Cancel",null).setPositiveButton("Share",(dialog,which)->{
                    ArrayList<Uri> uris=new ArrayList<>();String mime=null;
                    try{
                        for(int i=0;i<available.size();i++)if(checked[i]){
                            Document doc=available.get(i);uris.add(DocumentStorage.shareUri(this,DocumentStorage.resolve(this,doc.relativePath)));
                            if(mime==null)mime=doc.mimeType;else if(!mime.equals(doc.mimeType))mime="*/*";
                        }
                        if(uris.isEmpty()){toast("Select at least one document.");return;}
                        Intent send=new Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime==null?"*/*":mime)
                                .putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        ClipData clip=ClipData.newUri(getContentResolver(),"DocuVault documents",uris.get(0));
                        for(int i=1;i<uris.size();i++)clip.addItem(new ClipData.Item(uris.get(i)));
                        send.setClipData(clip);
                        startActivity(Intent.createChooser(send,"Share documents"));
                    }catch(Exception error){toast("Could not share the selected files.");}
                }).show();
    }

    private void confirmDeleteDocument(Document doc) {
        new MaterialAlertDialogBuilder(this).setTitle("Delete document?").setMessage("“" + doc.title + "” and its saved file will be removed from this device.")
                .setNegativeButton("Cancel", null).setPositiveButton("Delete", (d, w) -> DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> {
                    database.documentDao().delete(doc.id);
                    try { DocumentStorage.resolve(this, doc.relativePath).delete(); } catch (Exception ignored) { }
                })).show();
    }

    private void renderWarranties() {
        if (currentScreen != null) contentContainer.removeView(currentScreen);
        ScrollView scroll = section("warranties", "Warranties", "Keep track of products and the dates their cover ends.");
        LinearLayout page = pageOf(scroll);
        MaterialButton add = button("Add product"); add.setOnClickListener(v -> showProductDialog());
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-1, -2); addLp.topMargin = dp(18); page.addView(add, addLp);
        for (Product product : products) {
            if (selectedMemberId != 0 && product.familyMemberId != selectedMemberId) continue;
            StringBuilder info=new StringBuilder();
            if(product.brand!=null&&!product.brand.isEmpty())info.append(product.brand);
            if(product.model!=null&&!product.model.isEmpty()){if(info.length()>0)info.append(" · ");info.append(product.model);}
            if(info.length()>0)info.append("\n");
            if(product.purchaseDate!=null&&!product.purchaseDate.isEmpty())info.append("Purchased ").append(displayDate(product.purchaseDate)).append("\n");
            if(product.warrantyExpiry==null||product.warrantyExpiry.isEmpty())info.append("Warranty date not added");
            else info.append("Warranty ").append(warrantyStatus(product.warrantyExpiry)).append(" · expires ").append(displayDate(product.warrantyExpiry)).append(" at ").append(formatTime(product.warrantyReminderTime));
            page.addView(dataRow(product.name, info.toString(), () -> showProductActions(product)));
        }
        if (products.isEmpty()) page.addView(emptyState("No products yet", "Add a product and its warranty expiry date to track cover."));
    }

    private void showProductDialog() { showProductDialog(null); }
    private void showProductDialog(Product existing) {
        LinearLayout form = form();
        EditText name = field("Product name", existing==null?"":existing.name); EditText brand = field("Brand (optional)", existing==null?"":safe(existing.brand));
        EditText model = field("Model (optional)", existing==null?"":safe(existing.model)); EditText purchase = field("Purchase date (DD/MM/YYYY, optional)", existing==null||existing.purchaseDate==null?"":displayDate(existing.purchaseDate));
        EditText expiry = field("Warranty expiry (DD/MM/YYYY, optional)", existing==null||existing.warrantyExpiry==null?"":displayDate(existing.warrantyExpiry));
        EditText remindAt = field("Expiry reminder time", existing==null?"09:00":existing.warrantyReminderTime);
        purchase.setFocusable(false); purchase.setOnClickListener(v -> showDatePicker(purchase));
        expiry.setFocusable(false); expiry.setOnClickListener(v -> showDatePicker(expiry));
        remindAt.setFocusable(false); remindAt.setOnClickListener(v -> showTimePicker(remindAt));
        form.addView(name); form.addView(brand); form.addView(model); form.addView(purchase); form.addView(expiry); form.addView(remindAt);
        new MaterialAlertDialogBuilder(this).setTitle(existing==null?"Add product":"Edit product").setView(form).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    String productName = name.getText().toString().trim();
                    if (productName.isEmpty()) { toast("Enter a product name and try again."); return; }
                    String endDisplay = expiry.getText().toString().trim(), purchaseDisplay = purchase.getText().toString().trim();
                    String end = endDisplay.isEmpty() ? "" : toIsoDate(endDisplay);
                    String purchaseIso = purchaseDisplay.isEmpty() ? "" : toIsoDate(purchaseDisplay);
                    if ((!end.isEmpty() && !validDate(end)) || (!purchaseIso.isEmpty() && !validDate(purchaseIso))) { toast("Choose valid dates."); return; }
                    String expiryTime=remindAt.getText().toString().trim();
                    Product product = new Product(productName, blankToNull(brand.getText().toString()), blankToNull(model.getText().toString()), blankToNull(purchaseIso), blankToNull(end), expiryTime, existing==null?assignedMemberId():existing.familyMemberId);
                    DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> {
                        long id;
                        if(existing==null)id=database.productDao().insert(product);
                        else{product.id=existing.id;database.productDao().update(product);id=existing.id;cancelExpiryReminders(500000+(int)id*10);}
                        if (!end.isEmpty()) scheduleExpiryReminders("Warranty ends: " + productName, end, expiryTime, 500000 + (int) id * 10);
                    });
                    requestNotificationPermission();
                    toast(existing==null?"Product saved.":"Product updated.");
                }).show();
    }

    private void renderReminders() {
        if (currentScreen != null) contentContainer.removeView(currentScreen);
        ScrollView scroll = section("reminders", "Reminders", "Dates you want DocuVault to keep an eye on.");
        LinearLayout page = pageOf(scroll);
        MaterialButton add = button("Add reminder"); add.setOnClickListener(v -> showReminderDialog());
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-1, -2); addLp.topMargin = dp(18); page.addView(add, addLp);
        int shown = 0;
        for (Reminder reminder : reminders) {
            if (selectedMemberId != 0 && reminder.familyMemberId != selectedMemberId) continue;
            shown++;
            LinearLayout row = horizontal(); row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL);
            info.addView(text(reminder.title, 15, true, R.color.ink)); info.addView(text(displayDate(reminder.reminderDate) + " · " + formatTime(reminder.reminderTime), 13, false, R.color.muted));
            row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
            MaterialButton edit=smallButton("Edit");edit.setOnClickListener(v->showReminderDialog(reminder));row.addView(edit);
            MaterialButton delete = smallButton("Delete"); delete.setOnClickListener(v -> new MaterialAlertDialogBuilder(this).setMessage("Delete this reminder?").setNegativeButton("Cancel", null).setPositiveButton("Delete", (d,w) -> { cancelReminder((int) reminder.id); DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> database.reminderDao().delete(reminder.id)); }).show());
            row.addView(delete); page.addView(row);
            View divider = new View(this); divider.setBackgroundColor(ContextCompat.getColor(this, R.color.line));
            LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(-1, dp(1)); page.addView(divider, lineLp);
        }
        if (shown == 0) page.addView(emptyState("Nothing to remind you about yet", "Add an expiry date or a reminder for an important day."));
    }

    private void showReminderDialog() {
        showReminderDialog(null);
    }
    private void showReminderDialog(Reminder existing) {
        LinearLayout form = form(); EditText title = field("What should we remind you about?", "");
        if(existing!=null)title.setText(existing.title);
        EditText date = field("Date (DD/MM/YYYY)", existing==null?"":displayDate(existing.reminderDate)); date.setFocusable(false); date.setOnClickListener(v -> showDatePicker(date));
        EditText time = field("Time", existing==null?"09:00":existing.reminderTime); time.setFocusable(false); time.setOnClickListener(v -> showTimePicker(time));
        form.addView(title); form.addView(date); form.addView(time);
        new MaterialAlertDialogBuilder(this).setTitle(existing==null?"Add reminder":"Edit reminder").setView(form).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    String reminderTitle = title.getText().toString().trim(), dayDisplay = date.getText().toString().trim();
                    String day = dayDisplay.isEmpty() ? "" : toIsoDate(dayDisplay);
                    if (reminderTitle.isEmpty() || !validDate(day)) { toast("Enter a reminder and choose a date."); return; }
                    String selectedTime=time.getText().toString().trim();
                    Reminder reminder = new Reminder(reminderTitle, day, selectedTime, existing==null?assignedMemberId():existing.familyMemberId, existing!=null&&existing.completed);
                    DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> {
                        long id;
                        if(existing==null)id=database.reminderDao().insert(reminder);
                        else{reminder.id=existing.id;database.reminderDao().update(reminder);id=existing.id;cancelReminder((int)id);}
                        scheduleReminder(id, reminder);
                    });
                    requestNotificationPermission(); toast(existing==null?"Reminder saved.":"Reminder updated.");
                }).show();
    }

    private void scheduleReminder(long id, Reminder reminder) {
        try {
            if(reminder.completed){cancelReminder((int)id);return;}
            Calendar when = Calendar.getInstance();
            String[] parts = reminder.reminderDate.split("-");
            String[] hm=reminder.reminderTime.split(":");
            when.set(Integer.parseInt(parts[0]), Integer.parseInt(parts[1])-1, Integer.parseInt(parts[2]), Integer.parseInt(hm[0]), Integer.parseInt(hm[1]), 0);
            when.set(Calendar.MILLISECOND, 0);
            int leadDays=getPreferences(MODE_PRIVATE).getInt("expiry_lead_days",7);
            int intervalHours=getPreferences(MODE_PRIVATE).getInt("expiry_interval_hours",6);
            when.add(Calendar.DAY_OF_YEAR,-leadDays);
            if(when.getTimeInMillis()<System.currentTimeMillis())when=Calendar.getInstance();
            scheduleAt(reminder.title, when, (int) id, dateEndMillis(reminder.reminderDate,reminder.reminderTime),intervalHours);
        } catch (Exception ignored) { }
    }

    private void scheduleExpiryReminders(String title, String date, int requestBase) { scheduleExpiryReminders(title,date,"09:00",requestBase); }
    private void scheduleExpiryReminders(String title, String date, String time, int requestBase) {
        try {
            String[] parts=date.split("-");
            String[] hm=time.split(":");
            Calendar expiry=Calendar.getInstance();expiry.set(Integer.parseInt(parts[0]),Integer.parseInt(parts[1])-1,Integer.parseInt(parts[2]),Integer.parseInt(hm[0]),Integer.parseInt(hm[1]),0);expiry.set(Calendar.MILLISECOND,0);
            if(expiry.getTimeInMillis()<=System.currentTimeMillis()){cancelExpiryReminders(requestBase);return;}
            Calendar start=(Calendar)expiry.clone();start.add(Calendar.DAY_OF_YEAR,-getPreferences(MODE_PRIVATE).getInt("expiry_lead_days",7));
            if(start.getTimeInMillis()<System.currentTimeMillis())start=Calendar.getInstance();
            scheduleAt(title,start,requestBase,expiry.getTimeInMillis(),getPreferences(MODE_PRIVATE).getInt("expiry_interval_hours",6));
        } catch(Exception ignored) { }
    }

    private void scheduleAt(String title, Calendar when, int requestCode) {
        scheduleAt(title,when,requestCode,0,0);
    }
    private void scheduleAt(String title, Calendar when, int requestCode,long expiryAt,int intervalHours) {
        if(when.getTimeInMillis()<=System.currentTimeMillis())return;
        Intent intent=new Intent(this,ReminderReceiver.class).putExtra("title",title).putExtra("id",requestCode).putExtra("expiry_at",expiryAt).putExtra("interval_hours",intervalHours);
        PendingIntent pending=PendingIntent.getBroadcast(this,requestCode,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        AlarmManager alarms=(AlarmManager)getSystemService(ALARM_SERVICE);
        if(alarms!=null)alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when.getTimeInMillis(),pending);
    }

    private long dateEndMillis(String date,String time){try{String[] d=date.split("-"),t=time.split(":");Calendar c=Calendar.getInstance();c.set(Integer.parseInt(d[0]),Integer.parseInt(d[1])-1,Integer.parseInt(d[2]),Integer.parseInt(t[0]),Integer.parseInt(t[1]),0);c.set(Calendar.MILLISECOND,0);return c.getTimeInMillis();}catch(Exception e){return 0;}}
    private void cancelExpiryReminders(int base){for(int days:new int[]{30,7,1,0})cancelReminder(base+days);}

    private void cancelReminder(int requestCode) {
        Intent intent=new Intent(this,ReminderReceiver.class);
        PendingIntent pending=PendingIntent.getBroadcast(this,requestCode,intent,PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
        if(pending!=null){AlarmManager alarms=(AlarmManager)getSystemService(ALARM_SERVICE);if(alarms!=null)alarms.cancel(pending);pending.cancel();}
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 900);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults){
        super.onRequestPermissionsResult(requestCode,permissions,grantResults);
        if(requestCode==901){
            if(grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED)testNotification();
            else toast("Notifications are still off. You can enable them in Settings.");
        }
    }

    private void renderSettings() {
        if (currentScreen != null) contentContainer.removeView(currentScreen);
        ScrollView scroll = section("settings", "Settings", "Your files stay in private storage on this device.");
        LinearLayout page = pageOf(scroll);
        page.addView(dataRow("Appearance", "Choose light or dark display", () -> new MaterialAlertDialogBuilder(this).setTitle("Appearance").setItems(new String[]{"System default", "Light", "Dark"}, (d,w) -> {
            int mode = w == 0 ? AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM : (w == 1 ? AppCompatDelegate.MODE_NIGHT_NO : AppCompatDelegate.MODE_NIGHT_YES);
            getPreferences(MODE_PRIVATE).edit().putInt("night_mode", mode).apply(); AppCompatDelegate.setDefaultNightMode(mode);
        }).show()));
        page.addView(dataRow("Notifications", notificationStatus(), this::openNotificationSettings));
        page.addView(dataRow("Send a test notification", "Check that DocuVault notifications can reach this device", this::testNotification));
        page.addView(dataRow("Expiry reminder schedule", "Start "+getPreferences(MODE_PRIVATE).getInt("expiry_lead_days",7)+" days before · repeat every "+getPreferences(MODE_PRIVATE).getInt("expiry_interval_hours",6)+" hours", this::showExpiryScheduleDialog));
        page.addView(dataRow("Document categories", categories.size()+" categories · Manage categories", this::showCategoryManager));
        page.addView(dataRow("Family members", familyMembers.size() + " people on this device", this::showFamilyPicker));
        page.addView(dataRow("About DocuVault", "Documents and reminders stay on this device. Sharing only happens when you choose Share.", () -> new MaterialAlertDialogBuilder(this).setTitle("About DocuVault").setMessage("DocuVault keeps your documents in this app’s private storage. Back up important files yourself. If you uninstall the app, its local files are removed.").setPositiveButton("Got it", null).show()));
        page.addView(text("Storage used by saved files: " + storageUsage(), 13, false, R.color.muted));
    }

    private String notificationStatus(){
        boolean enabled=NotificationManagerCompat.from(this).areNotificationsEnabled();
        return enabled?"On · tap to open notification settings":"Off · tap to allow notifications";
    }
    private void openNotificationSettings(){
        Intent intent;
        if(Build.VERSION.SDK_INT>=26){intent=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName());}
        else {intent=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()));}
        try{startActivity(intent);}catch(Exception e){toast("Could not open notification settings.");}
    }
    private void testNotification(){
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},901);return;
        }
        if(!NotificationManagerCompat.from(this).areNotificationsEnabled()){
            new MaterialAlertDialogBuilder(this).setTitle("Notifications are off")
                    .setMessage("Allow notifications for DocuVault in Android settings, then tap Send test again.")
                    .setNegativeButton("Later",null).setPositiveButton("Open settings",(d,w)->openNotificationSettings()).show();return;
        }
        android.app.NotificationManager manager=(android.app.NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        if(Build.VERSION.SDK_INT>=26){
            android.app.NotificationChannel channel=new android.app.NotificationChannel("docuvault_reminders","DocuVault reminders",android.app.NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("Reminders for documents, products, and important dates");manager.createNotificationChannel(channel);
        }
        NotificationCompat.Builder notification=new NotificationCompat.Builder(this,"docuvault_reminders")
                .setSmallIcon(R.drawable.ic_vault).setContentTitle("DocuVault notifications are working")
                .setContentText("This is a test notification.").setPriority(NotificationCompat.PRIORITY_DEFAULT).setAutoCancel(true);
        try{NotificationManagerCompat.from(this).notify(99001,notification.build());toast("Test notification sent.");}
        catch(SecurityException e){toast("Android blocked the test notification. Check notification permission.");}
    }
    private void showExpiryScheduleDialog(){
        int currentDays=getPreferences(MODE_PRIVATE).getInt("expiry_lead_days",7),currentHours=getPreferences(MODE_PRIVATE).getInt("expiry_interval_hours",6);
        String[] options={"7 days before · every 6 hours","3 days before · every 6 hours","1 day before · every 6 hours","7 days before · every 12 hours","7 days before · every 3 hours"};
        int selected=currentDays==3?1:currentDays==1?2:currentHours==12?3:currentHours==3?4:0;
        new MaterialAlertDialogBuilder(this).setTitle("Expiry reminders").setSingleChoiceItems(options,selected,(dialog,which)->{
            int days=which==1?3:which==2?1:7;int hours=which==3?12:which==4?3:6;
            getPreferences(MODE_PRIVATE).edit().putInt("expiry_lead_days",days).putInt("expiry_interval_hours",hours).apply();
            rescheduleExpiryNotifications();dialog.dismiss();renderSettings();
        }).setNegativeButton("Cancel",null).show();
    }
    private void rescheduleExpiryNotifications(){
        for(Document document:documents)if(document.expiryDate!=null&&!document.expiryDate.isEmpty()){
            int base=200000+(int)document.id*10;cancelExpiryReminders(base);scheduleExpiryReminders("Document expires: "+document.title,document.expiryDate,base);
        }
        for(Product product:products)if(product.warrantyExpiry!=null&&!product.warrantyExpiry.isEmpty()){
            int base=500000+(int)product.id*10;cancelExpiryReminders(base);scheduleExpiryReminders("Warranty ends: "+product.name,product.warrantyExpiry,product.warrantyReminderTime,base);
        }
        for(Reminder reminder:reminders){cancelReminder((int)reminder.id);scheduleReminder(reminder.id,reminder);}
    }
    private void rescheduleAlarmsAfterLoad(){
        if(documentsLoaded&&productsLoaded&&remindersLoaded&&getPreferences(MODE_PRIVATE).getInt("alarm_schedule_version",0)<2){
            getPreferences(MODE_PRIVATE).edit().putInt("alarm_schedule_version",2).apply();rescheduleExpiryNotifications();
        }
    }
    @Override protected void onResume(){super.onResume();if(isScreen("settings"))renderSettings();}

    private String storageUsage() {
        File dir = new File(getFilesDir(), "documents"); long bytes = folderSize(dir);
        if (bytes < 1024) return bytes + " B"; if (bytes < 1024*1024) return (bytes/1024) + " KB"; return String.format(Locale.getDefault(), "%.1f MB", bytes/(1024.0*1024.0));
    }
    private long folderSize(File f) { if (!f.exists()) return 0; if (f.isFile()) return f.length(); long n=0; File[] children=f.listFiles(); if(children!=null) for(File c:children)n+=folderSize(c); return n; }

    private void renderHomeRecent() {
        TextView title = findViewById(R.id.recentEmptyTitle); TextView subtitle = findViewById(R.id.recentEmptySubtitle);
        if (title == null || subtitle == null) return;
        Document last=null; for(Document d:documents) if(selectedMemberId==0||d.familyMemberId==selectedMemberId){last=d;break;}
        if (last == null) { title.setText("Your documents start here"); subtitle.setText("Add a document to keep it close and easy to find."); }
        else { title.setText(last.title); subtitle.setText(last.category + " · Added " + displayDate(new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new Date(last.createdAt)))); }
    }
    private void renderHomeReminders() {
        TextView title=findViewById(R.id.homeReminderTitle), subtitle=findViewById(R.id.homeReminderSubtitle);
        if(title==null||subtitle==null)return;
        Reminder next=null; for(Reminder r:reminders) if(!r.completed&&(selectedMemberId==0||r.familyMemberId==selectedMemberId)){next=r;break;}
        if(next==null){title.setText("You’re all caught up");subtitle.setText("Expiry reminders will appear here.");}
        else {title.setText(next.title);subtitle.setText(displayDate(next.reminderDate)+" · "+formatTime(next.reminderTime));}
    }
    private void updateDashboardCounts() {
        TextView docs=findViewById(R.id.documentCount), warranties=findViewById(R.id.warrantyCount);
        int totalDocuments=0; for(Document d:documents)if(selectedMemberId==0||d.familyMemberId==selectedMemberId)totalDocuments++;
        if(docs!=null)docs.setText(String.valueOf(totalDocuments));
        if(warranties!=null){int active=0;String today=today();for(Product p:products)if((selectedMemberId==0||p.familyMemberId==selectedMemberId)&&p.warrantyExpiry!=null&&p.warrantyExpiry.compareTo(today)>=0)active++;warranties.setText(String.valueOf(active));}
    }

    private void showDatePicker(EditText output) {
        Calendar cal=Calendar.getInstance();
        new DatePickerDialog(this,(view,y,m,d)->output.setText(String.format(Locale.US,"%02d/%02d/%04d",d,m+1,y)),cal.get(Calendar.YEAR),cal.get(Calendar.MONTH),cal.get(Calendar.DAY_OF_MONTH)).show();
    }
    private void showTimePicker(EditText output){Calendar now=Calendar.getInstance();new TimePickerDialog(this,(view,hour,minute)->output.setText(String.format(Locale.US,"%02d:%02d",hour,minute)),now.get(Calendar.HOUR_OF_DAY),now.get(Calendar.MINUTE),true).show();}
    private String toIsoDate(String display){try{return new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new SimpleDateFormat("dd/MM/yyyy",Locale.US).parse(display));}catch(Exception e){return "";}}
    private String displayDate(String iso){try{return new SimpleDateFormat("dd/MM/yyyy",Locale.US).format(new SimpleDateFormat("yyyy-MM-dd",Locale.US).parse(iso));}catch(Exception e){return iso;}}
    private String formatTime(String value){try{return new SimpleDateFormat("h:mm a",Locale.getDefault()).format(new SimpleDateFormat("HH:mm",Locale.US).parse(value));}catch(Exception e){return value;}}
    private String warrantyStatus(String expiry) {
        if(expiry==null||expiry.isEmpty())return "No warranty date";
        if(expiry.compareTo(today())<0)return "Expired";
        try { long remain=new SimpleDateFormat("yyyy-MM-dd",Locale.US).parse(expiry).getTime()-new SimpleDateFormat("yyyy-MM-dd",Locale.US).parse(today()).getTime();if(remain<=30L*24*60*60*1000)return "Expiring soon"; } catch(Exception ignored) { }
        return "Active";
    }
    private String today() { return new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new Date()); }
    private boolean validDate(String date) {
        try { SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.US);f.setLenient(false);java.text.ParsePosition p=new java.text.ParsePosition(0);return f.parse(date,p)!=null&&p.getIndex()==date.length(); }
        catch(Exception e){return false;}
    }
    private String displayFamily(long id) { for(FamilyMember m:familyMembers)if(m.id==id)return m.name;return "My Documents"; }
    private long assignedMemberId() { if(selectedMemberId!=0)return selectedMemberId; for(FamilyMember m:familyMembers)if("My Documents".equals(m.name))return m.id; return 0; }
    private String removeExtension(String name){int dot=name.lastIndexOf('.');return dot>0?name.substring(0,dot):name;}
    private String fallback(String value,String otherwise){return value==null||value.trim().isEmpty()?otherwise:value.trim();}
    private String safe(String value){return value==null?"":value;}
    private String blankToNull(String value){return value.trim().isEmpty()?null:value.trim();}

    private void updateMemberLabel() {
        if(selectedMemberId==0){memberButton.setText("Everyone");return;}
        for(FamilyMember member:familyMembers)if(member.id==selectedMemberId){memberButton.setText(member.name);return;}
        saveSelectedMember(0);
    }
    private void showFamilyPicker() {
        List<String> choices=new ArrayList<>();choices.add("Everyone");for(FamilyMember m:familyMembers)choices.add(m.name);choices.add("+ Add family member");
        new MaterialAlertDialogBuilder(this).setTitle("Family members").setItems(choices.toArray(new String[0]),(d,w)->{
            if(w==choices.size()-1)showAddFamilyMember();else saveSelectedMember(w==0?0:familyMembers.get(w-1).id);
            if(isScreen("documents"))renderDocuments();if(isScreen("warranties"))renderWarranties();
            if(isScreen("reminders"))renderReminders();
        }).setNegativeButton("Close",null).show();
    }
    private void showAddFamilyMember() {
        EditText input=field("Name", "");new MaterialAlertDialogBuilder(this).setTitle("Add family member").setView(input).setNegativeButton("Cancel",null)
                .setPositiveButton("Add",(d,w)->{String name=input.getText().toString().trim();if(!name.isEmpty())familyViewModel.addMember(name);else toast("Enter a name.");}).show();
    }

    private void showAddCategoryDialog(){
        EditText name=field("Category name (for example, Bike details)","");
        new MaterialAlertDialogBuilder(this).setTitle("Add document category").setView(name).setNegativeButton("Cancel",null)
                .setPositiveButton("Add",(d,w)->{String clean=name.getText().toString().trim();if(clean.isEmpty()){toast("Enter a category name.");return;}
                    DocuVaultDatabase.DATABASE_EXECUTOR.execute(()->{if(database.documentCategoryDao().countName(clean)>0){runOnUiThread(()->toast("That category already exists."));return;}database.documentCategoryDao().insert(new DocumentCategory(clean));});
                }).show();
    }
    private void showCategoryManager(){new MaterialAlertDialogBuilder(this).setTitle("Document categories").setItems(categoryNames(),(d,which)->showCategoryActions(categories.get(which))).setPositiveButton("Add category",(d,w)->showAddCategoryDialog()).setNegativeButton("Done",null).show();}
    private String[] categoryNames(){String[] names=new String[categories.size()];for(int i=0;i<categories.size();i++)names[i]=categories.get(i).name;return names;}
    private void showCategoryActions(DocumentCategory category){
        if(category.name.equalsIgnoreCase("Personal")){new MaterialAlertDialogBuilder(this).setTitle("Personal").setMessage("Personal is the default category and can’t be renamed or removed.").setPositiveButton("Got it",null).show();return;}
        new MaterialAlertDialogBuilder(this).setTitle(category.name).setItems(new String[]{"Rename category","Remove category"},(d,which)->{if(which==0)renameCategory(category);else deleteCategory(category);}).show();
    }
    private void renameCategory(DocumentCategory category){
        EditText name=field("Category name",category.name);
        new MaterialAlertDialogBuilder(this).setTitle("Rename category").setView(name).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
            String replacement=name.getText().toString().trim();if(replacement.isEmpty()){toast("Enter a category name.");return;}
            DocuVaultDatabase.DATABASE_EXECUTOR.execute(()->{if(database.documentCategoryDao().countName(replacement)>0&&!replacement.equalsIgnoreCase(category.name)){runOnUiThread(()->toast("That category already exists."));return;}database.documentDao().renameCategory(category.name,replacement);database.documentCategoryDao().rename(category.id,replacement);});
            if(selectedCategory.equalsIgnoreCase(category.name))selectedCategory=replacement;
        }).show();
    }
    private void deleteCategory(DocumentCategory category){
        new MaterialAlertDialogBuilder(this).setTitle("Remove category?").setMessage("Documents in “"+category.name+"” will move to Personal. Their files won’t be deleted.")
                .setNegativeButton("Cancel",null).setPositiveButton("Move to Personal",(d,w)->{if(selectedCategory.equalsIgnoreCase(category.name))selectedCategory="All";DocuVaultDatabase.DATABASE_EXECUTOR.execute(()->{database.documentDao().moveCategoryToPersonal(category.name);database.documentCategoryDao().delete(category.id);});}).show();
    }
    private void chooseDocumentCategory(EditText target){
        if(categories.isEmpty()){target.setText("Personal");return;}
        String[] names=new String[categories.size()];for(int i=0;i<categories.size();i++)names[i]=categories.get(i).name;
        new MaterialAlertDialogBuilder(this).setTitle("Choose a category").setItems(names,(d,which)->target.setText(names[which])).show();
    }

    private void saveSelectedMember(long id){selectedMemberId=id;getPreferences(MODE_PRIVATE).edit().putLong("selected_member_id",id).apply();if(memberButton!=null)memberButton.setText(id==0?"Everyone":displayFamily(id));updateDashboardCounts();renderHomeRecent();renderHomeReminders();}

    private View dataRow(String title,String detail,Runnable action){MaterialCardView c=card();LinearLayout b=new LinearLayout(this);b.setOrientation(LinearLayout.VERTICAL);b.setPadding(dp(16),dp(14),dp(16),dp(14));b.addView(text(title,15,true,R.color.ink));TextView sub=text(detail,13,false,R.color.muted);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(4);b.addView(sub,p);c.addView(b);c.setOnClickListener(v->action.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(10);c.setLayoutParams(lp);return c;}
    private View emptyState(String title,String subtitle){LinearLayout b=new LinearLayout(this);b.setOrientation(LinearLayout.VERTICAL);b.setGravity(Gravity.CENTER);b.setPadding(dp(20),dp(42),dp(20),dp(36));b.addView(text(title,16,true,R.color.ink));TextView s=text(subtitle,13,false,R.color.muted);s.setGravity(Gravity.CENTER);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(6);b.addView(s,p);return b;}
    private MaterialCardView card(){MaterialCardView c=new MaterialCardView(this);c.setCardBackgroundColor(ContextCompat.getColor(this,R.color.surface));c.setStrokeColor(ContextCompat.getColor(this,R.color.line));c.setStrokeWidth(dp(1));c.setRadius(dp(18));c.setCardElevation(0);return c;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private LinearLayout form(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(24),dp(8),dp(24),0);return l;}
    private EditText field(String hint,String value){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setText(value);e.setTextSize(15);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(54));p.topMargin=dp(5);e.setLayoutParams(p);return e;}
    private TextView text(String value,int sp,boolean bold,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(ContextCompat.getColor(this,color));if(bold)t.setTypeface(null,1);return t;}
    private MaterialButton button(String label){MaterialButton b=new MaterialButton(this);b.setText(label);return b;}
    private MaterialButton smallButton(String label){MaterialButton b=new MaterialButton(this,null,com.google.android.material.R.attr.borderlessButtonStyle);b.setText(label);b.setTextSize(11);return b;}
    private void addSpace(LinearLayout parent,int height){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(height)));}
    private int dp(int value){return (int)(value*getResources().getDisplayMetrics().density+.5f);}
    private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}

    @Override public void onBackPressed() {
        if (currentScreen != null) {
            ((BottomNavigationView)findViewById(R.id.bottomNavigation)).setSelectedItemId(R.id.nav_home);
        } else super.onBackPressed();
    }
}
