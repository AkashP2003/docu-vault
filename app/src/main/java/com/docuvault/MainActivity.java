package com.docuvault;

import android.app.AlarmManager;
import android.app.DownloadManager;
import android.app.DatePickerDialog;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.database.Cursor;
import android.provider.Settings;
import android.content.ClipData;
import android.content.pm.PackageManager;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.speech.RecognizerIntent;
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
import com.docuvault.update.GitHubUpdateChecker;
import com.docuvault.update.UpdateConfig;
import com.docuvault.viewmodel.FamilyMemberViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.security.MessageDigest;

/** Main host for the offline-first DocuVault screens and actions. */
public class MainActivity extends AppCompatActivity {
    private static final int PICK_DOCUMENT = 40;
    private static final int CAPTURE_DOCUMENT = 41;
    private static final int CROP_DOCUMENT = 42;
    private static final int VOICE_SEARCH = 43;
    private static final int INSTALL_UPDATE = 44;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private DocuVaultDatabase database;
    private FamilyMemberViewModel familyViewModel;
    private List<FamilyMember> familyMembers = new ArrayList<>();
    private List<Document> documents = new ArrayList<>();
    private List<Product> products = new ArrayList<>();
    private List<Reminder> reminders = new ArrayList<>();
    private List<DocumentCategory> categories = new ArrayList<>();
    private String selectedCategory = "All";
    private boolean favoritesOnly;
    private long selectedMemberId;
    private MaterialButton memberButton;
    private FrameLayout contentContainer;
    private ScrollView homeScroll;
    private View currentScreen;
    private EditText documentSearch;
    private Uri cameraOutputUri;
    private String cameraRelativePath;
    private boolean documentsLoaded,productsLoaded,remindersLoaded;
    private boolean multiSelectMode;
    private final Set<Long> selectedDocumentIds = new LinkedHashSet<>();
    private TextView selectionCountLabel;
    private MaterialButton selectionModeButton, shareSelectedButton;
    private String selectedWarrantyFilter="All";
    private final ExecutorService updateIo=Executors.newSingleThreadExecutor();
    private final Handler updateHandler=new Handler(Looper.getMainLooper());
    private androidx.appcompat.app.AlertDialog updateCheckDialog,downloadDialog;
    private long activeDownloadId=-1;
    private File activeDownloadFile;
    private GitHubUpdateChecker.Release downloadingRelease;
    private GitHubUpdateChecker.Release pendingUpdatePrompt;
    private String pendingInstallPath;
    private boolean waitingForInstallPermission;
    private boolean updateCheckRunning;
    private android.widget.ProgressBar downloadProgressBar;
    private TextView downloadProgressText;
    private final Runnable downloadPoll=this::pollUpdateDownload;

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
        TextView greeting=findViewById(R.id.homeGreeting);
        greeting.setText(greetingText());
        int widthDp = getResources().getConfiguration().screenWidthDp;
        float fontScale = getResources().getConfiguration().fontScale;
        if (widthDp < 340 || fontScale > 1.15f) {
            findViewById(R.id.homeTagline).setVisibility(View.GONE);
            TextView brandName = findViewById(R.id.homeBrandName);
            brandName.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16);
            TextView headline = findViewById(R.id.homeHeadline);
            headline.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 24);
            View logo = findViewById(R.id.homeLogo);
            LinearLayout.LayoutParams logoParams = (LinearLayout.LayoutParams) logo.getLayoutParams();
            logoParams.width = dp(40); logoParams.height = dp(40); logo.setLayoutParams(logoParams);
            memberButton.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
            memberButton.setIconSize(dp(16));
            memberButton.setPadding(dp(8), 0, dp(8), 0);
        }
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
        findViewById(R.id.homeExpiryCard).setOnClickListener(view -> navigate(R.id.nav_warranties));
        BottomNavigationView navigation = findViewById(R.id.bottomNavigation);
        navigation.setItemHorizontalTranslationEnabled(false);
        // Keep every destination visible, but avoid five clipped labels on narrow
        // screens or when the user has increased Android's font size.
        if (fontScale > 1.15f || widthDp < 340) {
            navigation.setLabelVisibilityMode(
                    com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_SELECTED);
        }
        if (widthDp < 300) {
            navigation.getMenu().findItem(R.id.nav_documents).setTitle("Docs").setContentDescription("Documents");
            navigation.getMenu().findItem(R.id.nav_warranties).setTitle("Cover").setContentDescription("Warranties");
            navigation.getMenu().findItem(R.id.nav_reminders).setTitle("Alerts").setContentDescription("Reminders");
        }
        navigation.setOnItemSelectedListener(item -> { navigate(item.getItemId()); return true; });
        navigation.setSelectedItemId(R.id.nav_home);
        checkForUpdates(false);
    }

    private boolean isScreen(String name) { return currentScreen != null && name.equals(currentScreen.getTag()); }

    @Override protected void onSaveInstanceState(Bundle state){
        BottomNavigationView navigation=findViewById(R.id.bottomNavigation);
        state.putInt("selected_navigation_item",navigation==null?R.id.nav_home:navigation.getSelectedItemId());
        super.onSaveInstanceState(state);
    }

    @Override protected void onRestoreInstanceState(Bundle state){
        super.onRestoreInstanceState(state);
        int selected=state.getInt("selected_navigation_item",R.id.nav_home);
        BottomNavigationView navigation=findViewById(R.id.bottomNavigation);
        navigation.setSelectedItemId(selected);
        navigate(selected);
    }

    private void navigate(int id) {
        if (id != R.id.nav_documents) {
            multiSelectMode = false;
            selectedDocumentIds.clear();
        }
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
        TextView heading = text(title, 26, true, R.color.ink);
        heading.setTextAppearance(R.style.ScreenTitle);
        page.addView(heading);
        TextView sub = text(description, 14, false, R.color.muted);
        sub.setTextAppearance(R.style.SupportingText);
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
        ScrollView scroll = section("documents", "Documents", "Keep important files easy to find.");
        LinearLayout page = pageOf(scroll);
        LinearLayout actions = horizontal();
        MaterialButton add = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonStyle);
        add.setText("Add document");
        add.setIcon(ContextCompat.getDrawable(this, R.drawable.ic_add));
        add.setIconSize(dp(18)); add.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START); add.setIconPadding(dp(6)); add.setTextSize(12); add.setMaxLines(2); add.setPadding(dp(5),0,dp(5),0); add.setInsetTop(0); add.setInsetBottom(0);
        add.setCornerRadius(dp(16));
        add.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.navy)));
        add.setTextColor(ContextCompat.getColor(this,R.color.surface));
        if (getResources().getConfiguration().fontScale > 1.15f) add.setMinHeight(dp(64));
        add.setOnClickListener(v -> chooseDocument());
        actions.addView(add, new LinearLayout.LayoutParams(0, -2, 1));
        MaterialButton scan = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        scan.setText("Scan");
        scan.setIcon(ContextCompat.getDrawable(this,R.drawable.ic_scan));
        scan.setIconSize(dp(18));
        scan.setIconPadding(dp(6));
        scan.setCornerRadius(dp(16));
        scan.setStrokeColor(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.line)));
        scan.setOnClickListener(v -> scanDocument());
        LinearLayout.LayoutParams scanLp = new LinearLayout.LayoutParams(0, -2, 1);
        scanLp.leftMargin = dp(8);
        actions.addView(scan, scanLp);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(-1,-2);
        actionsLp.topMargin=dp(18);
        page.addView(actions,actionsLp);

        LinearLayout searchRow=horizontal();
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        TextInputLayout searchBox=new TextInputLayout(this);
        searchBox.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        searchBox.setHint("Search documents");
        searchBox.setEndIconMode(TextInputLayout.END_ICON_CLEAR_TEXT);
        searchBox.setBoxCornerRadii(dp(18),dp(18),dp(18),dp(18));
        documentSearch = new TextInputEditText(searchBox.getContext());
        documentSearch.setSingleLine(true);
        documentSearch.setTextSize(15);
        searchBox.setStartIconDrawable(android.R.drawable.ic_menu_search);
        searchBox.addView(documentSearch,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams searchBoxLp = new LinearLayout.LayoutParams(0, -2, 1);
        searchRow.addView(searchBox,searchBoxLp);
        MaterialCardView voiceSearchButton=card();
        voiceSearchButton.setRadius(dp(18));
        FrameLayout voiceButtonContent=new FrameLayout(this);
        ImageView microphone=new ImageView(this);
        microphone.setImageResource(R.drawable.ic_mic);
        microphone.setImageTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.icon_foreground)));
        FrameLayout.LayoutParams microphoneLp=new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER);
        voiceButtonContent.addView(microphone,microphoneLp);
        voiceSearchButton.addView(voiceButtonContent,new MaterialCardView.LayoutParams(-1,-1));
        voiceSearchButton.setContentDescription("Search documents by voice");
        voiceSearchButton.setClickable(true);voiceSearchButton.setFocusable(true);
        LinearLayout.LayoutParams voiceLp=new LinearLayout.LayoutParams(dp(48),dp(48));voiceLp.leftMargin=dp(8);
        searchRow.addView(voiceSearchButton,voiceLp);
        voiceSearchButton.setOnClickListener(v->startVoiceSearch());
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(-1, -2);
        searchLp.topMargin = dp(16);
        page.addView(searchRow, searchLp);

        LinearLayout selectionRow=horizontal();
        selectionRow.setGravity(Gravity.CENTER_VERTICAL);
        selectionCountLabel=text(multiSelectMode?"0 selected":"Select documents to share",12,false,R.color.muted);
        selectionRow.addView(selectionCountLabel,new LinearLayout.LayoutParams(0,-2,1));
        selectionModeButton=smallButton(multiSelectMode?"Cancel":"Select");
        selectionModeButton.setOnClickListener(v->{
            multiSelectMode=!multiSelectMode;
            if(!multiSelectMode)selectedDocumentIds.clear();
            updateDocumentSelectionUi();
            fillDocuments(listForCurrentDocumentScreen(),documentSearch.getText().toString());
        });
        selectionRow.addView(selectionModeButton);
        shareSelectedButton=smallButton("Share");
        shareSelectedButton.setIcon(ContextCompat.getDrawable(this,R.drawable.ic_share));
        shareSelectedButton.setOnClickListener(v->shareSelectedDocuments());
        selectionRow.addView(shareSelectedButton);
        LinearLayout.LayoutParams selectionLp=new LinearLayout.LayoutParams(-1,-2);
        selectionLp.topMargin=dp(4);
        page.addView(selectionRow,selectionLp);
        android.widget.HorizontalScrollView categoryScroll=new android.widget.HorizontalScrollView(this);
        categoryScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout categoryStrip=new LinearLayout(this);categoryStrip.setGravity(Gravity.CENTER_VERTICAL);categoryStrip.setOrientation(LinearLayout.HORIZONTAL);
        categoryScroll.setClipToPadding(false);
        categoryScroll.setPadding(0,0,0,0);
        categoryScroll.addView(categoryStrip,new android.widget.HorizontalScrollView.LayoutParams(-2,dp(48)));
        LinearLayout.LayoutParams categoryLp=new LinearLayout.LayoutParams(-1,dp(50));categoryLp.topMargin=dp(2);page.addView(categoryScroll,categoryLp);
        addCategoryChip(categoryStrip,"All");addFavoritesChip(categoryStrip);for(DocumentCategory category:categories)addCategoryChip(categoryStrip,category.name);
        if(categories.size()>3){TextView swipeHint=text("›",24,false,R.color.muted);swipeHint.setGravity(Gravity.CENTER);swipeHint.setContentDescription("More categories to the right");categoryStrip.addView(swipeHint,new LinearLayout.LayoutParams(dp(24),dp(42)));}
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        documentList=list;
        page.addView(list);
        documentSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int before, int count) { fillDocuments(list, s.toString()); }
            @Override public void afterTextChanged(Editable e) { }
        });
        fillDocuments(list, "");
        updateDocumentSelectionUi();
    }

    private LinearLayout documentList;
    private LinearLayout listForCurrentDocumentScreen(){return documentList;}
    private void updateDocumentSelectionUi(){
        if(selectionCountLabel==null||selectionModeButton==null||shareSelectedButton==null)return;
        selectionCountLabel.setText(multiSelectMode?selectedDocumentIds.size()+" selected":"Select documents to share");
        selectionModeButton.setText(multiSelectMode?"Cancel":"Select");
        shareSelectedButton.setVisibility(multiSelectMode?View.VISIBLE:View.GONE);
        shareSelectedButton.setEnabled(!selectedDocumentIds.isEmpty());
        shareSelectedButton.setAlpha(selectedDocumentIds.isEmpty()?.5f:1f);
    }

    private void fillDocuments(LinearLayout list, String query) {
        list.removeAllViews();
        int shown = 0;
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (Document doc : documents) {
            if (selectedMemberId != 0 && doc.familyMemberId != selectedMemberId) continue;
            if(favoritesOnly&&!doc.favorite)continue;
            if(!favoritesOnly&& !"All".equals(selectedCategory)&&!selectedCategory.equalsIgnoreCase(doc.category))continue;
            String value = (doc.title + " " + doc.category + " " + (doc.notes == null ? "" : doc.notes)).toLowerCase(Locale.ROOT);
            if (!value.contains(q)) continue;
            list.addView(documentRow(doc)); shown++;
        }
        if (shown == 0) {
            if(favoritesOnly&&q.isEmpty())list.addView(emptyState("No favourites yet","Mark a document as a favourite from its menu to find it here."));
            else if(q.isEmpty())list.addView(emptyState("No documents yet","Add important files to keep them close and easy to find.","Add document",this::chooseDocument));
            else list.addView(emptyState("No matching documents","Try a different title or category."));
        }
    }

    private void addCategoryChip(LinearLayout row,String name){
        Chip chip=new Chip(this);
        boolean selected=!favoritesOnly&&name.equalsIgnoreCase(selectedCategory);
        chip.setText(name);
        chip.setTextSize(12);
        chip.setCheckable(true);
        chip.setChecked(selected);
        chip.setChipIcon(ContextCompat.getDrawable(this,categoryIcon(name)));
        chip.setChipIconVisible(true);
        chip.setChipIconSize(dp(16));
        chip.setIconStartPadding(dp(2));
        chip.setIconEndPadding(dp(4));
        chip.setChipMinHeight(dp(36));
        chip.setChipCornerRadius(dp(18));
        chip.setChipStrokeWidth(dp(1));
        chip.setChipStrokeColor(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.line)));
        chip.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,selected?R.color.navy:R.color.surface)));
        chip.setTextColor(ContextCompat.getColor(this,selected?R.color.surface:R.color.ink));
        chip.setChipIconTint(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,selected?R.color.surface:R.color.icon_foreground)));
        chip.setEnsureMinTouchTargetSize(true);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(42));lp.rightMargin=dp(6);row.addView(chip,lp);
        chip.setOnClickListener(v->{favoritesOnly=false;selectedCategory=name;if(isScreen("documents"))renderDocuments();});
    }
    private void addFavoritesChip(LinearLayout row){
        Chip chip=new Chip(this);
        chip.setText("Favorites");chip.setTextSize(12);chip.setCheckable(true);chip.setChecked(favoritesOnly);
        chip.setChipIcon(ContextCompat.getDrawable(this,android.R.drawable.btn_star_big_on));chip.setChipIconVisible(true);chip.setChipIconSize(dp(16));
        chip.setIconStartPadding(dp(2));chip.setIconEndPadding(dp(4));chip.setChipMinHeight(dp(36));chip.setChipCornerRadius(dp(18));chip.setChipStrokeWidth(dp(1));
        chip.setChipStrokeColor(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.line)));
        chip.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,favoritesOnly?R.color.navy:R.color.surface)));
        chip.setTextColor(ContextCompat.getColor(this,favoritesOnly?R.color.surface:R.color.ink));
        chip.setChipIconTint(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,favoritesOnly?R.color.surface:R.color.icon_foreground)));
        chip.setEnsureMinTouchTargetSize(true);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(42));lp.rightMargin=dp(6);row.addView(chip,lp);
        chip.setOnClickListener(v->{favoritesOnly=!favoritesOnly;selectedCategory="All";if(isScreen("documents"))renderDocuments();});
    }

    private void startVoiceSearch(){
        Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT,"Say what you want to find");
        try{startActivityForResult(intent,VOICE_SEARCH);}catch(ActivityNotFoundException error){toast("Voice search is not available on this device.");}
    }
    private int categoryIcon(String name){String n=name.toLowerCase(Locale.ROOT);if(n.equals("all"))return R.drawable.ic_document;if(n.contains("personal"))return R.drawable.ic_member;if(n.contains("bike")||n.contains("vehicle")||n.contains("car"))return R.drawable.ic_warranty;if(n.contains("mark")||n.contains("school")||n.contains("education"))return R.drawable.ic_document;return R.drawable.ic_folder;}

    private View documentRow(Document doc) {
        MaterialCardView card = card();
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(14), dp(10), dp(8), dp(10));
        ImageView icon = new ImageView(this);
        icon.setImageResource(documentTypeIcon(doc));
        icon.setImageTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.icon_foreground)));
        icon.setBackgroundResource(R.drawable.bg_icon_blue);
        icon.setPadding(dp(9), dp(9), dp(9), dp(9));
        box.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL);
        TextView title=text(doc.title,15,true,R.color.ink);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(title);
        String owner=displayFamily(doc.familyMemberId);
        String details=doc.category+(owner==null||owner.isEmpty()?"":" · "+owner);
        if(doc.expiryDate!=null&&!doc.expiryDate.isEmpty())details+=" · Expires "+displayDate(doc.expiryDate);
        TextView metadata=text(details,12,false,R.color.muted);
        metadata.setMaxLines(2);
        metadata.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(metadata);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(0, -2, 1);
        infoLp.leftMargin = dp(12); box.addView(info, infoLp);
        MaterialButton more = new MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle);
        more.setIcon(ContextCompat.getDrawable(this,R.drawable.ic_more));
        more.setMinWidth(dp(40));
        more.setContentDescription("Actions for "+doc.title);
        more.setVisibility(multiSelectMode?View.GONE:View.VISIBLE);
        more.setOnClickListener(v -> showDocumentActions(doc));
        box.addView(more);
        card.addView(box);
        boolean selected=selectedDocumentIds.contains(doc.id);
        if(selected){card.setCardBackgroundColor(ContextCompat.getColor(this,R.color.teal_soft));card.setStrokeColor(ContextCompat.getColor(this,R.color.teal));}
        card.setContentDescription(doc.title+", "+details+(selected?", selected":""));
        card.setOnClickListener(v -> {if(multiSelectMode)toggleDocumentSelection(doc);else openDocument(doc);});
        card.setOnLongClickListener(v->{if(!multiSelectMode)multiSelectMode=true;toggleDocumentSelection(doc);return true;});
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10);
        card.setLayoutParams(lp);
        return card;
    }

    private void toggleDocumentSelection(Document document){
        if(selectedDocumentIds.contains(document.id))selectedDocumentIds.remove(document.id);else selectedDocumentIds.add(document.id);
        updateDocumentSelectionUi();
        if(documentList!=null)fillDocuments(documentList,documentSearch==null?"":documentSearch.getText().toString());
    }

    private int documentTypeIcon(Document doc){
        String mime=doc.mimeType==null?"":doc.mimeType.toLowerCase(Locale.ROOT);
        if(mime.contains("pdf"))return R.drawable.ic_pdf;
        if(mime.startsWith("image/"))return R.drawable.ic_image;
        return categoryIcon(doc.category);
    }

    private void shareSelectedDocuments(){
        if(selectedDocumentIds.isEmpty())return;
        ArrayList<Uri> uris=new ArrayList<>();
        String mime=null;
        try{
            for(Document document:documents)if(selectedDocumentIds.contains(document.id)){
                uris.add(DocumentStorage.shareUri(this,DocumentStorage.resolve(this,document.relativePath)));
                if(mime==null)mime=document.mimeType;else if(!mime.equals(document.mimeType))mime="*/*";
            }
            if(uris.isEmpty()){toast("Select at least one document.");return;}
            Intent send=new Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime==null?"*/*":mime)
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ClipData clip=ClipData.newUri(getContentResolver(),"DocuVault documents",uris.get(0));
            for(int i=1;i<uris.size();i++)clip.addItem(new ClipData.Item(uris.get(i)));
            send.setClipData(clip);
            startActivity(Intent.createChooser(send,"Share documents"));
            selectedDocumentIds.clear();multiSelectMode=false;updateDocumentSelectionUi();
            if(documentList!=null)fillDocuments(documentList,documentSearch==null?"":documentSearch.getText().toString());
        }catch(Exception error){toast("Could not share the selected files.");}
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
        if(requestCode==VOICE_SEARCH&&resultCode==RESULT_OK&&data!=null){
            ArrayList<String> matches=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if(matches!=null&&!matches.isEmpty()&&documentSearch!=null){
                documentSearch.setText(matches.get(0));
                documentSearch.setSelection(documentSearch.length());
            }
        } else if (requestCode == CROP_DOCUMENT && resultCode == RESULT_OK && data != null) {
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
        } else if(requestCode==INSTALL_UPDATE&&resultCode!=RESULT_OK){
            toast("Installation was cancelled or didn't complete.");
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
            startActivity(new Intent(this,DocumentPreviewActivity.class).putExtra("path",doc.relativePath).putExtra("mime",doc.mimeType).putExtra("title",doc.title).putExtra("category",doc.category));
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
        ScrollView scroll = section("warranties", "Warranties", "See what’s covered and what needs attention.");
        LinearLayout page = pageOf(scroll);
        int active=0,soon=0,expired=0;
        for(Product product:products)if(selectedMemberId==0||product.familyMemberId==selectedMemberId){
            String status=warrantyStatus(product.warrantyExpiry);
            if("Active".equals(status))active++;else if("Expiring soon".equals(status))soon++;else if("Expired".equals(status))expired++;
        }
        page.addView(warrantySummary(active,soon,expired));
        MaterialButton add = button("Add product");
        add.setIcon(ContextCompat.getDrawable(this,R.drawable.ic_add));add.setIconSize(dp(18));add.setCornerRadius(dp(16));
        add.setOnClickListener(v -> showProductDialog());
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-1, -2); addLp.topMargin = dp(14); page.addView(add, addLp);
        android.widget.HorizontalScrollView filterScroll=new android.widget.HorizontalScrollView(this);filterScroll.setHorizontalScrollBarEnabled(false);filterScroll.setClipToPadding(false);
        LinearLayout filterRow=horizontal();filterRow.setGravity(Gravity.CENTER_VERTICAL);filterScroll.addView(filterRow,new android.widget.HorizontalScrollView.LayoutParams(-2,dp(48)));
        String[] filters={"All","Active","Expiring soon","Expired"};
        for(String filter:filters)addFilterChip(filterRow,filter,selectedWarrantyFilter.equals(filter),()->{selectedWarrantyFilter=filter;renderWarranties();});
        LinearLayout.LayoutParams filterLp=new LinearLayout.LayoutParams(-1,dp(50));filterLp.topMargin=dp(8);page.addView(filterScroll,filterLp);
        int shown=0;
        for (Product product : products) {
            if (selectedMemberId != 0 && product.familyMemberId != selectedMemberId) continue;
            String status=warrantyStatus(product.warrantyExpiry);
            if(!"All".equals(selectedWarrantyFilter)&&!selectedWarrantyFilter.equals(status))continue;
            shown++;
            page.addView(productRow(product,status));
        }
        if (shown == 0) {
            if("All".equals(selectedWarrantyFilter))page.addView(emptyState("No products yet", "Add a product to keep its warranty dates handy.","Add product",this::showProductDialog));
            else page.addView(emptyState("No "+selectedWarrantyFilter.toLowerCase(Locale.ROOT)+" warranties","Try another status filter."));
        }
    }

    private View warrantySummary(int active,int soon,int expired){
        MaterialCardView card=card();LinearLayout row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(12),dp(12),dp(12));
        addSummaryMetric(row,String.valueOf(active),"Active",R.color.teal);
        addSummaryMetric(row,String.valueOf(soon),"Expiring",R.color.amber);
        addSummaryMetric(row,String.valueOf(expired),"Expired",R.color.danger);
        card.addView(row);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(14);card.setLayoutParams(lp);return card;
    }
    private void addSummaryMetric(LinearLayout row,String count,String label,int color){
        LinearLayout metric=new LinearLayout(this);metric.setOrientation(LinearLayout.VERTICAL);metric.setGravity(Gravity.CENTER);TextView number=text(count,19,true,color);number.setGravity(Gravity.CENTER);metric.addView(number);TextView caption=text(label,11,false,R.color.muted);caption.setGravity(Gravity.CENTER);metric.addView(caption);row.addView(metric,new LinearLayout.LayoutParams(0,-2,1));
    }
    private void addFilterChip(LinearLayout row,String label,boolean selected,Runnable action){
        Chip chip=new Chip(this);chip.setText(label);chip.setTextSize(12);chip.setCheckable(true);chip.setChecked(selected);chip.setChipMinHeight(dp(36));chip.setChipCornerRadius(dp(18));chip.setChipStrokeWidth(dp(1));chip.setChipStrokeColor(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.line)));chip.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,selected?R.color.navy:R.color.surface)));chip.setTextColor(ContextCompat.getColor(this,selected?R.color.surface:R.color.ink));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(42));lp.rightMargin=dp(6);row.addView(chip,lp);chip.setOnClickListener(v->action.run());
    }
    private View productRow(Product product,String status){
        MaterialCardView card=card();LinearLayout row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(14),dp(14),dp(10),dp(14));
        boolean expiring="Expiring soon".equals(status),expired="Expired".equals(status);
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_warranty);icon.setImageTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.icon_foreground)));icon.setBackgroundResource(expiring||expired?R.drawable.bg_icon_amber:R.drawable.bg_icon_teal);icon.setPadding(dp(9),dp(9),dp(9),dp(9));row.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout details=new LinearLayout(this);details.setOrientation(LinearLayout.VERTICAL);TextView name=text(product.name,15,true,R.color.ink);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);details.addView(name);
        String meta=(product.brand==null?"":product.brand)+(product.model==null||product.model.isEmpty()?"":" · "+product.model);
        if(meta.isEmpty())meta="Product warranty";
        details.addView(text(meta,12,false,R.color.muted));
        if(product.warrantyExpiry!=null&&!product.warrantyExpiry.isEmpty())details.addView(text("Ends "+displayDate(product.warrantyExpiry)+" · "+formatTime(product.warrantyReminderTime),12,false,R.color.muted));
        LinearLayout.LayoutParams detailLp=new LinearLayout.LayoutParams(0,-2,1);detailLp.leftMargin=dp(12);row.addView(details,detailLp);
        int badgeColor=expired?R.color.danger:expiring?R.color.amber:R.color.teal;
        TextView badge=text(status,10,true,badgeColor);badge.setPadding(dp(8),dp(5),dp(8),dp(5));badge.setBackgroundResource(expired?R.drawable.bg_status_danger:expiring?R.drawable.bg_status_amber:R.drawable.bg_status_teal);row.addView(badge);
        card.addView(row);card.setContentDescription(product.name+", "+status+(product.warrantyExpiry==null?"":"; ends "+displayDate(product.warrantyExpiry)));card.setOnClickListener(v->showProductActions(product));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);card.setLayoutParams(lp);return card;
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
        ScrollView scroll = section("reminders", "Reminders", "Important dates, all in one place.");
        LinearLayout page = pageOf(scroll);
        MaterialButton add = button("Add reminder");add.setIcon(ContextCompat.getDrawable(this,R.drawable.ic_add));add.setIconSize(dp(18));add.setCornerRadius(dp(16));add.setOnClickListener(v -> showReminderDialog());
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-1, -2); addLp.topMargin = dp(16); page.addView(add, addLp);
        List<Reminder> overdue=new ArrayList<>(),upcoming=new ArrayList<>(),completed=new ArrayList<>();
        for(Reminder reminder:reminders)if(selectedMemberId==0||reminder.familyMemberId==selectedMemberId){if(reminder.completed)completed.add(reminder);else if(reminder.reminderDate.compareTo(today())<0)overdue.add(reminder);else upcoming.add(reminder);}
        if(!overdue.isEmpty()){page.addView(sectionLabel("Overdue"));for(Reminder reminder:overdue)page.addView(reminderRow(reminder,true));}
        if(!upcoming.isEmpty()){page.addView(sectionLabel("Upcoming"));for(Reminder reminder:upcoming)page.addView(reminderRow(reminder,false));}
        if(!completed.isEmpty()){page.addView(sectionLabel("Completed"));for(Reminder reminder:completed)page.addView(reminderRow(reminder,false));}
        if(overdue.isEmpty()&&upcoming.isEmpty()&&completed.isEmpty())page.addView(emptyState("Nothing coming up","Add an important date and DocuVault will remind you.","Add reminder",this::showReminderDialog));
    }

    private View reminderRow(Reminder reminder,boolean overdue){
        MaterialCardView card=card();LinearLayout row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(14),dp(12),dp(8),dp(12));
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_calendar);icon.setImageTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.icon_foreground)));icon.setBackgroundResource(overdue?R.drawable.bg_icon_amber:R.drawable.bg_icon_blue);icon.setPadding(dp(9),dp(9),dp(9),dp(9));row.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout details=new LinearLayout(this);details.setOrientation(LinearLayout.VERTICAL);TextView title=text(reminder.title,14,true,R.color.ink);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);details.addView(title);details.addView(text(displayDate(reminder.reminderDate)+" · "+formatTime(reminder.reminderTime),12,false,R.color.muted));
        LinearLayout.LayoutParams detailsLp=new LinearLayout.LayoutParams(0,-2,1);detailsLp.leftMargin=dp(12);row.addView(details,detailsLp);
        if(overdue){TextView badge=text("Overdue",10,true,R.color.amber);badge.setPadding(dp(8),dp(5),dp(8),dp(5));badge.setBackgroundResource(R.drawable.bg_status_amber);row.addView(badge);}
        MaterialButton more=new MaterialButton(this,null,com.google.android.material.R.attr.borderlessButtonStyle);more.setIcon(ContextCompat.getDrawable(this,R.drawable.ic_more));more.setContentDescription("Reminder actions");more.setOnClickListener(v->showReminderActions(reminder));row.addView(more);
        card.addView(row);card.setOnClickListener(v->showReminderDialog(reminder));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);card.setLayoutParams(lp);return card;
    }

    private void showReminderActions(Reminder reminder){
        String completeAction=reminder.completed?"Mark as upcoming":"Mark completed";
        new MaterialAlertDialogBuilder(this).setTitle(reminder.title).setItems(new String[]{"Edit",completeAction,"Delete"},(dialog,which)->{
            if(which==0)showReminderDialog(reminder);
            else if(which==1){Reminder updated=new Reminder(reminder.title,reminder.reminderDate,reminder.reminderTime,reminder.familyMemberId,!reminder.completed);updated.id=reminder.id;DocuVaultDatabase.DATABASE_EXECUTOR.execute(()->{database.reminderDao().update(updated);if(updated.completed)cancelReminder((int)updated.id);else scheduleReminder(updated.id,updated);});}
            else new MaterialAlertDialogBuilder(this).setMessage("Delete this reminder?").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{cancelReminder((int)reminder.id);DocuVaultDatabase.DATABASE_EXECUTOR.execute(()->database.reminderDao().delete(reminder.id));}).show();
        }).show();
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
        ScrollView scroll = section("settings", "Settings", "Make DocuVault work the way you do.");
        LinearLayout page = pageOf(scroll);
        page.addView(sectionLabel("Preferences"));
        page.addView(dataRow("Appearance", "Choose light or dark display", () -> new MaterialAlertDialogBuilder(this).setTitle("Appearance").setItems(new String[]{"System default", "Light", "Dark"}, (d,w) -> {
            int mode = w == 0 ? AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM : (w == 1 ? AppCompatDelegate.MODE_NIGHT_NO : AppCompatDelegate.MODE_NIGHT_YES);
            getPreferences(MODE_PRIVATE).edit().putInt("night_mode", mode).apply(); AppCompatDelegate.setDefaultNightMode(mode);
        }).show()));
        page.addView(sectionLabel("Notifications"));
        page.addView(dataRow("Notifications", notificationStatus(), this::openNotificationSettings));
        page.addView(dataRow("Send a test notification", "Check that DocuVault notifications can reach this device", this::testNotification));
        page.addView(dataRow("Expiry reminder schedule", "Start "+getPreferences(MODE_PRIVATE).getInt("expiry_lead_days",7)+" days before · repeat every "+getPreferences(MODE_PRIVATE).getInt("expiry_interval_hours",6)+" hours", this::showExpiryScheduleDialog));
        page.addView(sectionLabel("People and categories"));
        page.addView(dataRow("Document categories", categories.size()+" "+(categories.size()==1?"category":"categories")+" · Manage categories", this::showCategoryManager));
        page.addView(dataRow("Family members", familyMembers.size() + " people on this device", this::showFamilyPicker));
        page.addView(sectionLabel("About"));
        page.addView(dataRow("Check for Updates", "Current version "+installedVersionName()+" · Check GitHub for a newer APK", () -> checkForUpdates(true)));
        page.addView(dataRow("About DocuVault", "Documents and reminders stay on this device. Sharing only happens when you choose Share.", () -> new MaterialAlertDialogBuilder(this).setTitle("About DocuVault").setMessage("DocuVault keeps your documents in this app’s private storage. Back up important files yourself. If you uninstall the app, its local files are removed.").setPositiveButton("Got it", null).show()));
        TextView storage=text("Storage used by saved files: "+storageUsage(),12,false,R.color.muted);LinearLayout.LayoutParams storageLp=new LinearLayout.LayoutParams(-1,-2);storageLp.topMargin=dp(10);storage.setPadding(dp(4),dp(5),dp(4),dp(14));page.addView(storage,storageLp);
    }

    private void checkForUpdates(boolean manual) {
        android.content.SharedPreferences prefs=getSharedPreferences(UpdateConfig.PREFERENCES_NAME,MODE_PRIVATE);
        long now=System.currentTimeMillis();
        if(!manual&&now-prefs.getLong(UpdateConfig.KEY_LAST_CHECK_MILLIS,0)<UpdateConfig.AUTOMATIC_CHECK_INTERVAL_MILLIS)return;
        if(updateCheckRunning){if(manual)toast("Already checking for updates.");return;}
        updateCheckRunning=true;
        prefs.edit().putLong(UpdateConfig.KEY_LAST_CHECK_MILLIS,now).apply();
        if(manual)showUpdateCheckProgress();
        long installedCode=installedVersionCode();
        updateIo.execute(()->{
            try{
                GitHubUpdateChecker.Release release=GitHubUpdateChecker.checkLatest();
                runOnUiThread(()->{
                    updateCheckRunning=false;
                    if(updateCheckDialog!=null){updateCheckDialog.dismiss();updateCheckDialog=null;}
                    if(isFinishing()||isDestroyed())return;
                    if(release.versionCode<=installedCode){
                        if(manual)new MaterialAlertDialogBuilder(this).setTitle("You're up to date")
                                .setMessage("DocuVault "+installedVersionName()+" is the latest version available.")
                                .setPositiveButton("OK",null).show();
                    }else{
                        android.content.SharedPreferences updatePrefs=getSharedPreferences(UpdateConfig.PREFERENCES_NAME,MODE_PRIVATE);
                        long lastNotified=updatePrefs.getLong(UpdateConfig.KEY_LAST_NOTIFIED_VERSION_CODE,0);
                        if(manual||release.versionCode>lastNotified){
                            if(getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))showAvailableUpdate(release);
                            else pendingUpdatePrompt=release;
                        }
                    }
                });
            }catch(Exception error){
                android.util.Log.w("DocuVaultUpdates","Unable to check GitHub release information",error);
                runOnUiThread(()->{
                    updateCheckRunning=false;
                    if(updateCheckDialog!=null){updateCheckDialog.dismiss();updateCheckDialog=null;}
                    if(manual&&!isFinishing()&&!isDestroyed())new MaterialAlertDialogBuilder(this)
                            .setTitle("Couldn't check for updates").setMessage(error.getMessage()==null?"Try again later.":error.getMessage())
                            .setPositiveButton("OK",null).show();
                });
            }
        });
    }

    private void showUpdateCheckProgress(){
        LinearLayout content=new LinearLayout(this);content.setGravity(Gravity.CENTER_VERTICAL);content.setPadding(dp(24),dp(8),dp(24),dp(8));
        android.widget.ProgressBar spinner=new android.widget.ProgressBar(this);spinner.setIndeterminate(true);content.addView(spinner,new LinearLayout.LayoutParams(dp(28),dp(28)));
        TextView label=text("Checking GitHub releases…",14,false,R.color.ink);LinearLayout.LayoutParams labelLp=new LinearLayout.LayoutParams(-2,-2);labelLp.leftMargin=dp(16);content.addView(label,labelLp);
        updateCheckDialog=new MaterialAlertDialogBuilder(this).setTitle("Check for Updates").setView(content).setCancelable(false).show();
    }

    private void showAvailableUpdate(GitHubUpdateChecker.Release release){
        getSharedPreferences(UpdateConfig.PREFERENCES_NAME,MODE_PRIVATE).edit()
                .putLong(UpdateConfig.KEY_LAST_NOTIFIED_VERSION_CODE,release.versionCode).apply();
        StringBuilder message=new StringBuilder();
        message.append("Installed version: ").append(installedVersionName()).append(" (versionCode ").append(installedVersionCode()).append(")\n")
                .append("Available version: ").append(release.versionName).append(" (versionCode ").append(release.versionCode).append(")");
        if(!release.releaseNotes.isEmpty())message.append("\n\nRelease notes\n").append(release.releaseNotes);
        new MaterialAlertDialogBuilder(this).setTitle("DocuVault update available")
                .setMessage(message.toString())
                .setPositiveButton("Update Now",(dialog,which)->downloadUpdate(release))
                .setNegativeButton("Later",null).show();
    }

    private void downloadUpdate(GitHubUpdateChecker.Release release){
        try{
            File directory=getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if(directory==null)throw new IOException("Android could not open the update download folder.");
            if(!directory.exists()&&!directory.mkdirs())throw new IOException("Android could not create the update download folder.");
            File destination=new File(directory,String.format(Locale.ROOT,UpdateConfig.APK_ASSET_NAME_PATTERN,release.tagName));
            if(destination.exists()&&!destination.delete())throw new IOException("Please remove the previous update file and try again.");
            DownloadManager manager=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);
            if(manager==null)throw new IOException("Android downloads are unavailable on this device.");
            DownloadManager.Request request=new DownloadManager.Request(Uri.parse(release.apkUrl))
                    .setTitle("DocuVault update "+release.versionName)
                    .setDescription("Downloading the verified app update")
                    .setMimeType("application/vnd.android.package-archive")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setDestinationInExternalFilesDir(this,Environment.DIRECTORY_DOWNLOADS,destination.getName());
            activeDownloadId=manager.enqueue(request);
            activeDownloadFile=destination;downloadingRelease=release;
            showDownloadProgress();
            updateHandler.post(downloadPoll);
        }catch(Exception error){
            android.util.Log.w("DocuVaultUpdates","Could not start APK download",error);
            new MaterialAlertDialogBuilder(this).setTitle("Download couldn't start")
                    .setMessage(error.getMessage()==null?"Check available storage and try again.":error.getMessage())
                    .setPositiveButton("OK",null).show();
        }
    }

    private void showDownloadProgress(){
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(24),dp(8),dp(24),dp(8));
        downloadProgressText=text("Starting download…",13,false,R.color.muted);content.addView(downloadProgressText);
        downloadProgressBar=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);downloadProgressBar.setMax(100);downloadProgressBar.setIndeterminate(true);
        LinearLayout.LayoutParams progressLp=new LinearLayout.LayoutParams(-1,dp(8));progressLp.topMargin=dp(14);content.addView(downloadProgressBar,progressLp);
        downloadDialog=new MaterialAlertDialogBuilder(this).setTitle("Downloading update")
                .setView(content).setNegativeButton("Cancel",(dialog,which)->cancelUpdateDownload())
                .setCancelable(false).show();
    }

    private void pollUpdateDownload(){
        if(activeDownloadId<0||isFinishing())return;
        DownloadManager manager=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);
        if(manager==null){failUpdateDownload("Android downloads are unavailable on this device.");return;}
        try(Cursor cursor=manager.query(new DownloadManager.Query().setFilterById(activeDownloadId))){
            if(cursor==null||!cursor.moveToFirst()){failUpdateDownload("The APK download could not be found.");return;}
            int status=cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            long downloaded=cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total=cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            if(status==DownloadManager.STATUS_SUCCESSFUL){
                updateHandler.removeCallbacks(downloadPoll);
                if(downloadDialog!=null){downloadDialog.dismiss();downloadDialog=null;}
                activeDownloadId=-1;downloadProgressBar=null;downloadProgressText=null;
                verifyDownloadedUpdate(activeDownloadFile,downloadingRelease);
                return;
            }
            if(status==DownloadManager.STATUS_FAILED){
                int reason=cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                failUpdateDownload(downloadFailureMessage(reason));return;
            }
            if(downloadProgressText!=null&&downloadProgressBar!=null){
                if(total>0){downloadProgressBar.setIndeterminate(false);downloadProgressBar.setProgress((int)Math.min(100,downloaded*100/total));downloadProgressText.setText("Downloaded "+android.text.format.Formatter.formatShortFileSize(this,downloaded)+" of "+android.text.format.Formatter.formatShortFileSize(this,total));}
                else{downloadProgressBar.setIndeterminate(true);downloadProgressText.setText("Waiting for download…");}
            }
            updateHandler.postDelayed(downloadPoll,500);
        }catch(Exception error){
            android.util.Log.w("DocuVaultUpdates","Could not read APK download status",error);
            failUpdateDownload("The download status could not be checked. Try again.");
        }
    }

    private String downloadFailureMessage(int reason){
        if(reason==DownloadManager.ERROR_INSUFFICIENT_SPACE)return "There isn't enough free storage to download the update.";
        if(reason==DownloadManager.ERROR_CANNOT_RESUME)return "The download stopped. Please try again on a stable connection.";
        if(reason==DownloadManager.ERROR_FILE_ERROR||reason==DownloadManager.ERROR_DEVICE_NOT_FOUND)return "Android couldn't save the update file. Check device storage and try again.";
        if(reason==DownloadManager.ERROR_HTTP_DATA_ERROR||reason==DownloadManager.ERROR_UNHANDLED_HTTP_CODE)return "GitHub could not provide the APK. Please try again later.";
        return "The download failed. Check your connection and try again.";
    }

    private void failUpdateDownload(String message){
        updateHandler.removeCallbacks(downloadPoll);
        DownloadManager manager=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);
        if(manager!=null&&activeDownloadId>=0)manager.remove(activeDownloadId);
        activeDownloadId=-1;
        if(activeDownloadFile!=null)activeDownloadFile.delete();
        if(downloadDialog!=null){downloadDialog.dismiss();downloadDialog=null;}
        downloadProgressBar=null;downloadProgressText=null;
        if(!isFinishing())new MaterialAlertDialogBuilder(this).setTitle("Update download failed").setMessage(message).setPositiveButton("OK",null).show();
    }

    private void cancelUpdateDownload(){
        updateHandler.removeCallbacks(downloadPoll);
        DownloadManager manager=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);
        if(manager!=null&&activeDownloadId>=0)manager.remove(activeDownloadId);
        activeDownloadId=-1;if(activeDownloadFile!=null)activeDownloadFile.delete();
        downloadDialog=null;downloadProgressBar=null;downloadProgressText=null;
    }

    private void verifyDownloadedUpdate(File apk,GitHubUpdateChecker.Release release){
        try{
            if(apk==null||release==null||!apk.isFile()||apk.length()==0)throw new IOException("The downloaded APK is empty or missing.");
            long flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
            PackageInfo candidate=getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(),(int)flags);
            if(candidate==null)throw new IOException("Android couldn't read the downloaded APK.");
            if(!getPackageName().equals(candidate.packageName))throw new IOException("This release contains a different app and can't update DocuVault.");
            long code=packageVersionCode(candidate);
            if(code!=release.versionCode||code<=installedVersionCode())throw new IOException("The APK version does not match the release information.");
            PackageInfo installed=getPackageInfo(getPackageName(),flags);
            if(!signingCertificates(installed).equals(signingCertificates(candidate)))throw new IOException("This APK was signed with a different certificate and can't update this installation.");
            pendingInstallPath=apk.getAbsolutePath();
            if(!canInstallPackages()){
                new MaterialAlertDialogBuilder(this).setTitle("Allow DocuVault updates")
                        .setMessage("Android needs your permission to let DocuVault open downloaded app updates. Enable “Allow from this source” on the next screen, then return here.")
                        .setNegativeButton("Cancel",(dialog,which)->{pendingInstallPath=null;apk.delete();})
                        .setPositiveButton("Open settings",(dialog,which)->{
                            try{
                                waitingForInstallPermission=true;
                                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));
                            }catch(ActivityNotFoundException error){
                                waitingForInstallPermission=false;
                                new MaterialAlertDialogBuilder(this).setTitle("Open Android settings")
                                        .setMessage("Enable “Allow from this source” in Android Settings → Apps → DocuVault → Install unknown apps, then try again.")
                                        .setPositiveButton("OK",null).show();
                            }
                        }).show();
            }else installPendingUpdate();
        }catch(Exception error){
            android.util.Log.w("DocuVaultUpdates","Downloaded APK validation failed",error);
            pendingInstallPath=null;if(apk!=null)apk.delete();
            new MaterialAlertDialogBuilder(this).setTitle("Update couldn't be verified")
                    .setMessage(error.getMessage()==null?"Download the update again from GitHub.":error.getMessage())
                    .setPositiveButton("OK",null).show();
        }
    }

    private boolean canInstallPackages(){
        if(Build.VERSION.SDK_INT<26)return true;
        try{
            return getPackageManager().canRequestPackageInstalls();
        }catch(SecurityException error){
            // Some Android builds throw here when the installed APK predates the
            // install permission in its manifest. Treat that as permission off so
            // the user is sent to Android's per-app setting instead of seeing a
            // misleading APK verification failure.
            android.util.Log.w("DocuVaultUpdates","Android rejected the install permission check; opening install-source settings",error);
            return false;
        }
    }
    private void installPendingUpdate(){
        if(pendingInstallPath==null)return;
        File apk=new File(pendingInstallPath);
        if(!apk.isFile()){pendingInstallPath=null;toast("The downloaded update file is no longer available.");return;}
        try{
            Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".files",apk);
            Intent install=new Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
                    .putExtra(Intent.EXTRA_RETURN_RESULT,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(install,INSTALL_UPDATE);
            pendingInstallPath=null;
        }catch(ActivityNotFoundException|IllegalArgumentException|SecurityException error){
            android.util.Log.w("DocuVaultUpdates","Could not open Android package installer",error);
            new MaterialAlertDialogBuilder(this).setTitle("Installer unavailable").setMessage("Android couldn't open the package installer. You can find the downloaded APK in DocuVault's app storage and try again.")
                    .setPositiveButton("OK",null).show();
        }
    }

    private long installedVersionCode(){try{return packageVersionCode(getPackageInfo(getPackageName(),0));}catch(Exception ignored){return 0;}}
    private String installedVersionName(){try{String value=getPackageInfo(getPackageName(),0).versionName;return value==null?"unknown":value;}catch(Exception ignored){return "unknown";}}
    private PackageInfo getPackageInfo(String name,long flags)throws PackageManager.NameNotFoundException{
        if(Build.VERSION.SDK_INT>=33)return getPackageManager().getPackageInfo(name,PackageManager.PackageInfoFlags.of(flags));
        return getPackageManager().getPackageInfo(name,(int)flags);
    }
    private long packageVersionCode(PackageInfo info){return Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;}
    private java.util.List<String> signingCertificates(PackageInfo info)throws Exception{
        Signature[] signatures;
        if(Build.VERSION.SDK_INT>=28&&info.signingInfo!=null)signatures=info.signingInfo.getApkContentsSigners();
        else signatures=info.signatures;
        if(signatures==null||signatures.length==0)throw new IOException("Android couldn't verify the APK signing certificate.");
        java.util.List<String> hashes=new ArrayList<>();
        for(Signature signature:signatures){byte[] digest=MessageDigest.getInstance("SHA-256").digest(signature.toByteArray());StringBuilder hex=new StringBuilder();for(byte value:digest)hex.append(String.format(Locale.ROOT,"%02x",value&0xff));hashes.add(hex.toString());}
        Collections.sort(hashes);return hashes;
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
    @Override protected void onResume(){super.onResume();if(isScreen("settings"))renderSettings();if(pendingUpdatePrompt!=null){GitHubUpdateChecker.Release release=pendingUpdatePrompt;pendingUpdatePrompt=null;showAvailableUpdate(release);}if(waitingForInstallPermission){waitingForInstallPermission=false;if(canInstallPackages())installPendingUpdate();else{pendingInstallPath=null;new MaterialAlertDialogBuilder(this).setTitle("Installation permission needed").setMessage("Allow DocuVault to install updates in Android settings, then check for the update again.").setPositiveButton("Got it",null).show();}}}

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
        int active=0, expiring=0;
        for(Product p:products)if((selectedMemberId==0||p.familyMemberId==selectedMemberId)&&p.warrantyExpiry!=null&&!p.warrantyExpiry.isEmpty()&&p.warrantyExpiry.compareTo(today())>=0){active++;if(daysUntil(p.warrantyExpiry)<=30)expiring++;}
        if(warranties!=null)warranties.setText(String.valueOf(active));
        TextView expiringText=findViewById(R.id.homeExpiringSubtitle);
        if(expiringText!=null)expiringText.setText(expiring==0?"No warranties ending in the next 30 days":expiring+" warranty"+(expiring==1?"":"ies")+" ending in the next 30 days");
    }

    private String greetingText(){
        int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return hour<12?"Good morning":hour<18?"Good afternoon":"Good evening";
    }
    private int daysUntil(String iso){
        try{SimpleDateFormat format=new SimpleDateFormat("yyyy-MM-dd",Locale.US);format.setLenient(false);long end=format.parse(iso).getTime();Calendar start=Calendar.getInstance();start.set(Calendar.HOUR_OF_DAY,0);start.set(Calendar.MINUTE,0);start.set(Calendar.SECOND,0);start.set(Calendar.MILLISECOND,0);return (int)((end-start.getTimeInMillis())/(24L*60*60*1000));}catch(Exception e){return Integer.MAX_VALUE;}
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

    private TextView sectionLabel(String value){TextView label=text(value,13,true,R.color.muted);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(18);lp.bottomMargin=dp(2);label.setLayoutParams(lp);return label;}
    private int settingIcon(String title){String value=title.toLowerCase(Locale.ROOT);if(value.contains("notification"))return R.drawable.ic_bell;if(value.contains("reminder")||value.contains("expiry"))return R.drawable.ic_calendar;if(value.contains("family")||value.contains("people"))return R.drawable.ic_member;if(value.contains("categor"))return R.drawable.ic_folder;if(value.contains("about"))return R.drawable.ic_vault;return R.drawable.ic_settings;}
    private View dataRow(String title,String detail,Runnable action){
        MaterialCardView card=card();
        LinearLayout row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(14),dp(13),dp(12),dp(13));
        ImageView icon=new ImageView(this);icon.setImageResource(settingIcon(title));icon.setImageTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.icon_foreground)));icon.setBackgroundResource(R.drawable.bg_icon_blue);icon.setPadding(dp(9),dp(9),dp(9),dp(9));row.addView(icon,new LinearLayout.LayoutParams(dp(40),dp(40)));
        LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);TextView heading=text(title,14,true,R.color.ink);labels.addView(heading);TextView sub=text(detail,12,false,R.color.muted);sub.setMaxLines(3);sub.setEllipsize(android.text.TextUtils.TruncateAt.END);LinearLayout.LayoutParams subLp=new LinearLayout.LayoutParams(-1,-2);subLp.topMargin=dp(3);labels.addView(sub,subLp);
        LinearLayout.LayoutParams labelLp=new LinearLayout.LayoutParams(0,-2,1);labelLp.leftMargin=dp(12);row.addView(labels,labelLp);
        ImageView chevron=new ImageView(this);chevron.setImageResource(R.drawable.ic_chevron_right);chevron.setImageTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.muted)));row.addView(chevron,new LinearLayout.LayoutParams(dp(20),dp(20)));
        card.addView(row);card.setClickable(true);card.setFocusable(true);card.setContentDescription(title+". "+detail);card.setOnClickListener(v->action.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(7);card.setLayoutParams(lp);return card;
    }
    private View emptyState(String title,String subtitle){return emptyState(title,subtitle,null,null);}
    private View emptyState(String title,String subtitle,String action,Runnable onAction){
        MaterialCardView card=card();
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setGravity(Gravity.CENTER);content.setPadding(dp(22),dp(26),dp(22),dp(24));
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_folder);icon.setImageTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.icon_foreground)));icon.setBackgroundResource(R.drawable.bg_icon_blue);icon.setPadding(dp(11),dp(11),dp(11),dp(11));icon.setContentDescription("");content.addView(icon,new LinearLayout.LayoutParams(dp(44),dp(44)));
        TextView titleView=text(title,16,true,R.color.ink);titleView.setGravity(Gravity.CENTER);LinearLayout.LayoutParams titleLp=new LinearLayout.LayoutParams(-1,-2);titleLp.topMargin=dp(13);content.addView(titleView,titleLp);
        TextView description=text(subtitle,13,false,R.color.muted);description.setGravity(Gravity.CENTER);LinearLayout.LayoutParams descriptionLp=new LinearLayout.LayoutParams(-1,-2);descriptionLp.topMargin=dp(5);content.addView(description,descriptionLp);
        if(action!=null&&onAction!=null){MaterialButton button=button(action);button.setOnClickListener(v->onAction.run());LinearLayout.LayoutParams actionLp=new LinearLayout.LayoutParams(-2,-2);actionLp.topMargin=dp(14);content.addView(button,actionLp);}
        card.addView(content);LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(-1,-2);cardLp.topMargin=dp(14);card.setLayoutParams(cardLp);return card;
    }
    private MaterialCardView card(){MaterialCardView c=new MaterialCardView(this);c.setCardBackgroundColor(ContextCompat.getColor(this,R.color.surface));c.setStrokeColor(ContextCompat.getColor(this,R.color.line));c.setStrokeWidth(dp(1));c.setRadius(dp(20));c.setCardElevation(0);c.setRippleColor(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.teal_soft)));return c;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private LinearLayout form(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(20),dp(8),dp(20),dp(2));return l;}
    private EditText field(String hint,String value){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setText(value);e.setTextSize(15);e.setTextColor(ContextCompat.getColor(this,R.color.ink));e.setHintTextColor(ContextCompat.getColor(this,R.color.muted));e.setBackgroundResource(R.drawable.bg_input_field);e.setPadding(dp(14),0,dp(14),0);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(56));p.topMargin=dp(8);e.setLayoutParams(p);return e;}
    private TextView text(String value,int sp,boolean bold,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(ContextCompat.getColor(this,color));if(bold)t.setTypeface(null,1);return t;}
    private MaterialButton button(String label){MaterialButton b=new MaterialButton(this);b.setText(label);b.setTextSize(14);b.setAllCaps(false);b.setCornerRadius(dp(16));b.setMinHeight(dp(48));b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,R.color.navy)));b.setTextColor(ContextCompat.getColor(this,R.color.surface));return b;}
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
