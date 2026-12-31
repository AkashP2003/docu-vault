package com.docuvault;

import android.app.DownloadManager;
import android.app.DatePickerDialog;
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
import com.docuvault.add.DocumentSuggester;
import com.docuvault.backup.BackupManager;
import com.docuvault.lock.AppLock;
import com.docuvault.ui.DocumentEditor;
import com.docuvault.ui.Ui;
import com.docuvault.data.database.DocuVaultDatabase;
import com.docuvault.data.entity.Document;
import com.docuvault.data.entity.DocumentCategory;
import com.docuvault.data.entity.FamilyMember;
import com.docuvault.data.entity.Product;
import com.docuvault.data.entity.Reminder;
import com.docuvault.reminder.ReminderPlan;
import com.docuvault.reminder.ReminderScheduler;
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
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions;
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning;
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult;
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
    static final String EXTRA_OPEN_TAB = "open_tab";
    private static final int PICK_DOCUMENT = 40;
    private static final int CAPTURE_DOCUMENT = 41;
    private static final int CROP_DOCUMENT = 42;
    private static final int VOICE_SEARCH = 43;
    private static final int INSTALL_UPDATE = 44;
    private static final int SCAN_DOCUMENT = 45;
    private static final int EXPORT_BACKUP = 46;
    private static final int RESTORE_BACKUP = 47;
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
    private boolean showAllAttention;
    private android.widget.HorizontalScrollView categoryScrollView;
    private long selectedMemberId;
    private int currentTab;
    private String selectedUpcomingFilter = "All";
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
        contentContainer = findViewById(R.id.contentContainer);
        homeScroll = findViewById(R.id.homeScroll);
        selectedMemberId = getPreferences(MODE_PRIVATE).getLong("selected_member_id", 0L);
        familyViewModel.getMembers().observe(this, members -> {
            familyMembers = members == null ? new ArrayList<>() : members;
            checkSelectedMember();
            if (currentTab == R.id.nav_home) showHome();
            if (isScreen("documents")) renderDocuments();
        });
        database.documentDao().observeAll().observe(this, value -> {
            documents = value == null ? new ArrayList<>() : value;
            documentsLoaded=true;syncReminders();
            maybeShowWelcome();
            refreshDatedViews();
            if (isScreen("documents")) renderDocuments();
        });
        database.productDao().observeAll().observe(this, value -> {
            products = value == null ? new ArrayList<>() : value;
            productsLoaded=true;syncReminders();
            refreshDatedViews();
            if (isScreen("warranties")) renderWarranties();
        });
        database.reminderDao().observeAll().observe(this, value -> {
            reminders = value == null ? new ArrayList<>() : value;
            remindersLoaded=true;syncReminders();
            refreshDatedViews();
        });
        database.documentCategoryDao().observeAll().observe(this,value->{categories=value==null?new ArrayList<>():value;if(isScreen("documents"))renderDocuments();if(isScreen("settings"))renderSettings();});
        findViewById(R.id.nav_settings).setOnClickListener(view -> navigate(R.id.nav_settings));
        findViewById(R.id.addFab).setOnClickListener(view -> showAddSheet());
        findViewById(R.id.homeSearch).setOnClickListener(view -> openSearch());
        findViewById(R.id.viewAllReminders).setOnClickListener(view -> openTab(R.id.nav_reminders));
        BottomNavigationView navigation = findViewById(R.id.bottomNavigation);
        int widthDp = getResources().getConfiguration().screenWidthDp;
        float fontScale = getResources().getConfiguration().fontScale;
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
            navigation.getMenu().findItem(R.id.nav_reminders).setTitle("Dates").setContentDescription("Upcoming");
        }
        navigation.setOnItemSelectedListener(item -> { navigate(item.getItemId()); return true; });
        navigation.setSelectedItemId(R.id.nav_home);
        if (savedInstanceState == null) openRequestedTab(getIntent());
        checkForUpdates(false);
    }

    @Override public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        openRequestedTab(intent);
    }

    /** A tapped notification opens the list that holds its item. */
    private void openRequestedTab(Intent intent) {
        String tab = intent.getStringExtra(EXTRA_OPEN_TAB);
        if (tab == null) return;
        int id = tab.equals("documents") ? R.id.nav_documents : tab.equals("warranties") ? R.id.nav_warranties : R.id.nav_reminders;
        openTab(id);
    }

    private void openTab(int id) { ((BottomNavigationView) findViewById(R.id.bottomNavigation)).setSelectedItemId(id); }

    private void openSearch() {
        openTab(R.id.nav_documents);
        documentSearch.requestFocus();
        documentSearch.post(() -> {
            android.view.inputmethod.InputMethodManager keyboard = getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (keyboard != null) keyboard.showSoftInput(documentSearch, 0);
        });
    }

    private void refreshDatedViews() {
        if (currentTab == R.id.nav_home) { renderHomeAttention(); renderHomeRecent(); }
        if (isScreen("reminders")) renderReminders();
    }

    private void syncReminders() {
        if (!documentsLoaded || !productsLoaded || !remindersLoaded) return;
        android.content.Context app = getApplicationContext();
        io.execute(() -> ReminderScheduler.sync(app));
    }

    private boolean isScreen(String name) { return currentScreen != null && name.equals(currentScreen.getTag()); }

    @Override protected void onSaveInstanceState(Bundle state){
        BottomNavigationView navigation=findViewById(R.id.bottomNavigation);
        state.putInt("selected_navigation_item",currentTab==0?R.id.nav_home:currentTab);
        super.onSaveInstanceState(state);
    }

    @Override protected void onRestoreInstanceState(Bundle state){
        super.onRestoreInstanceState(state);
        int selected=state.getInt("selected_navigation_item",R.id.nav_home);
        BottomNavigationView navigation=findViewById(R.id.bottomNavigation);
        if(selected!=R.id.nav_settings)navigation.setSelectedItemId(selected);
        navigate(selected);
    }

    private void navigate(int id) {
        currentTab = id;
        findViewById(R.id.addFab).setVisibility(id == R.id.nav_settings ? View.GONE : View.VISIBLE);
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
        ((TextView) findViewById(R.id.homeGreeting)).setText(greetingText());
        renderMemberChips();
        renderHomeAttention();
        renderHomeRecent();
    }

    private ScrollView section(String tag, String title, String description) {
        int previousScroll = isScreen(tag) ? currentScreen.getScrollY() : 0;
        ScrollView scroll = new ScrollView(this);
        if (previousScroll > 0) scroll.post(() -> scroll.scrollTo(0, previousScroll));
        scroll.setTag(tag);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        page.setPadding(pad, dp(22), pad, dp(100));
        scroll.addView(page);
        TextView heading = text(title, 26, true, R.color.ink);
        heading.setTextAppearance(R.style.ScreenTitle);
        page.addView(heading);
        TextView sub = text(description, 14, false, R.color.muted);
        sub.setTextAppearance(R.style.SupportingText);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(6);
        page.addView(sub, subLp);
        if (selectedMemberId != 0 && !"settings".equals(tag)) {
            Chip filter = Ui.chip(this, "Showing " + displayFamily(selectedMemberId) + "  ✕", true);
            filter.setContentDescription("Showing " + displayFamily(selectedMemberId) + " only. Tap to show everyone.");
            filter.setOnClickListener(v -> { saveSelectedMember(0); navigate(currentTab); });
            page.addView(filter, new LinearLayout.LayoutParams(-2, -2));
        }
        currentScreen = scroll;
        contentContainer.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        return scroll;
    }

    private LinearLayout pageOf(ScrollView scroll) { return (LinearLayout) scroll.getChildAt(0); }

    private void renderDocuments() {
        if (currentScreen != null) contentContainer.removeView(currentScreen);
        boolean rerender = isScreen("documents");
        String previousQuery = rerender && documentSearch != null ? documentSearch.getText().toString() : "";
        int previousChipScroll = rerender && categoryScrollView != null ? categoryScrollView.getScrollX() : 0;
        ScrollView scroll = section("documents", "Documents", "Keep important files easy to find.");
        LinearLayout page = pageOf(scroll);
        selectionModeButton=smallButton(multiSelectMode?"Cancel":"Select");
        selectionModeButton.setTextSize(15);
        View heading=page.getChildAt(0);
        page.removeViewAt(0);
        LinearLayout titleRow=horizontal();titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        titleRow.addView(selectionModeButton);
        page.addView(titleRow,0);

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
        selectionCountLabel=text("",14,false,R.color.muted);
        selectionRow.addView(selectionCountLabel,new LinearLayout.LayoutParams(0,-2,1));
        selectionModeButton.setOnClickListener(v->{
            multiSelectMode=!multiSelectMode;
            if(!multiSelectMode)selectedDocumentIds.clear();
            updateDocumentSelectionUi();
            fillDocuments(listForCurrentDocumentScreen(),documentSearch.getText().toString());
        });
        shareSelectedButton=smallButton("Share");
        shareSelectedButton.setIcon(ContextCompat.getDrawable(this,R.drawable.ic_share));
        shareSelectedButton.setOnClickListener(v->shareSelectedDocuments());
        selectionRow.addView(shareSelectedButton);
        LinearLayout.LayoutParams selectionLp=new LinearLayout.LayoutParams(-1,-2);
        selectionLp.topMargin=dp(4);
        page.addView(selectionRow,selectionLp);
        selectionBar=selectionRow;
        android.widget.HorizontalScrollView categoryScroll=new android.widget.HorizontalScrollView(this);
        categoryScroll.setHorizontalScrollBarEnabled(false);
        categoryScrollView=categoryScroll;
        if(previousChipScroll>0)categoryScroll.post(()->categoryScroll.scrollTo(previousChipScroll,0));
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
        documentSearch.setText(previousQuery);
        documentSearch.setSelection(documentSearch.length());
        documentSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int before, int count) { fillDocuments(list, s.toString()); }
            @Override public void afterTextChanged(Editable e) { }
        });
        fillDocuments(list, previousQuery);
        updateDocumentSelectionUi();
    }

    private LinearLayout documentList;
    private View selectionBar;
    private LinearLayout listForCurrentDocumentScreen(){return documentList;}
    private void updateDocumentSelectionUi(){
        if(selectionCountLabel==null||selectionModeButton==null||shareSelectedButton==null)return;
        selectionBar.setVisibility(multiSelectMode?View.VISIBLE:View.GONE);
        selectionCountLabel.setText(selectedDocumentIds.size()+" selected");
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
            else if(q.isEmpty())list.addView(emptyState("No documents yet","Scan or choose a file to keep it close.","Add document",this::showAddSheet));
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
        TextView metadata=text(details,13,false,R.color.muted);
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
        if(!multiSelectMode&&doc.expiryDate!=null&&!doc.expiryDate.isEmpty())box.addView(statusBadge(ReminderPlan.daysUntil(doc.expiryDate,System.currentTimeMillis())));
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

    private void showAddSheet() {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout content = form();
        content.setPadding(dp(16), dp(16), dp(16), dp(24));
        content.addView(text("Add to DocuVault", 20, true, R.color.ink));
        content.addView(sheetRow(sheet, R.drawable.ic_scan, "Scan document", "Use the camera. Edges are found for you", this::scanDocument));
        content.addView(sheetRow(sheet, R.drawable.ic_folder, "Choose a file", "PDF or image from this phone", this::chooseDocument));
        content.addView(sheetRow(sheet, R.drawable.ic_warranty, "Product warranty", "Track when cover ends", this::showProductDialog));
        content.addView(sheetRow(sheet, R.drawable.ic_bell, "Reminder", "A date you don't want to miss", this::showReminderDialog));
        sheet.setContentView(scrollable(content));
        sheet.show();
    }

    private View sheetRow(BottomSheetDialog sheet, int icon, String title, String detail, Runnable action) {
        View row = listRow(icon, R.color.icon_foreground, R.drawable.bg_icon_blue, title, detail, null, () -> { sheet.dismiss(); action.run(); });
        return row;
    }

    /** An icon, two lines of text and an optional view at the end. */
    private View listRow(int iconRes, int tint, int iconBackground, String title, String detail, View end, Runnable action) {
        MaterialCardView card=card();LinearLayout row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(14),dp(12),dp(12),dp(12));
        ImageView icon=new ImageView(this);icon.setImageResource(iconRes);icon.setImageTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this,tint)));icon.setBackgroundResource(iconBackground);icon.setPadding(dp(9),dp(9),dp(9),dp(9));row.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);
        TextView heading=text(title,15,true,R.color.ink);heading.setMaxLines(2);heading.setEllipsize(android.text.TextUtils.TruncateAt.END);labels.addView(heading);
        labels.addView(text(detail,13,false,R.color.muted));
        LinearLayout.LayoutParams labelLp=new LinearLayout.LayoutParams(0,-2,1);labelLp.leftMargin=dp(12);labelLp.rightMargin=dp(8);row.addView(labels,labelLp);
        if(end!=null)row.addView(end);
        card.addView(row);card.setContentDescription(title+", "+detail);card.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);card.setLayoutParams(lp);return card;
    }

    private TextView badge(String label, int color, int background) {
        TextView view=text(label,12,true,color);view.setPadding(dp(9),dp(5),dp(9),dp(5));view.setBackgroundResource(background);return view;
    }

    private TextView statusBadge(int days) {
        if(days<0)return badge("Expired",R.color.danger,R.drawable.bg_status_danger);
        if(days<=30)return badge(days==0?"Today":days==1?"1 day":days+" days",R.color.amber,R.drawable.bg_status_amber);
        return badge("Valid",R.color.teal,R.drawable.bg_status_teal);
    }

    /** Google's scanner finds edges and cleans up pages; the plain camera is the fallback. */
    private void scanDocument() {
        GmsDocumentScannerOptions options = new GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(20)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG, GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build();
        GmsDocumentScanning.getClient(options).getStartScanIntent(this)
                .addOnSuccessListener(sender -> {
                    try { startIntentSenderForResult(sender, SCAN_DOCUMENT, null, 0, 0, 0); }
                    catch (android.content.IntentSender.SendIntentException error) { scanWithCamera(); }
                })
                .addOnFailureListener(error -> scanWithCamera());
    }

    private void scanWithCamera() {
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

    private void importDocument(Uri uri, String mime, String name) {
        io.execute(() -> {
            try {
                String path = DocumentStorage.importFile(this, uri, mime);
                runOnUiThread(() -> prepareDocument(name, mime, path));
            } catch (Exception error) { runOnUiThread(() -> toast("Could not save that file. Check available storage and try again.")); }
        });
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if(requestCode==SCAN_DOCUMENT){
            GmsDocumentScanningResult scan=resultCode==RESULT_OK?GmsDocumentScanningResult.fromActivityResultIntent(data):null;
            if(scan==null)return;
            if(scan.getPages()!=null&&scan.getPages().size()==1)importDocument(scan.getPages().get(0).getImageUri(),"image/jpeg","Scanned document");
            else if(scan.getPdf()!=null)importDocument(scan.getPdf().getUri(),"application/pdf","Scanned document");
            return;
        }
        if(requestCode==EXPORT_BACKUP||requestCode==RESTORE_BACKUP){
            if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null){
                if(requestCode==EXPORT_BACKUP)askBackupPassword(data.getData());else askRestorePassword(data.getData());
            }
            return;
        }
        if(requestCode==VOICE_SEARCH&&resultCode==RESULT_OK&&data!=null){
            ArrayList<String> matches=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if(matches!=null&&!matches.isEmpty()&&documentSearch!=null){
                documentSearch.setText(matches.get(0));
                documentSearch.setSelection(documentSearch.length());
            }
        } else if (requestCode == CROP_DOCUMENT && resultCode == RESULT_OK && data != null) {
            String path=data.getStringExtra("path"), mime=data.getStringExtra("mime");
            if(path!=null&&mime!=null){if(cameraRelativePath!=null)new File(getFilesDir(),cameraRelativePath).delete();cameraRelativePath=null;prepareDocument("Scanned document",mime,path);}
        } else if(requestCode==CROP_DOCUMENT){
            if(cameraRelativePath!=null)new File(getFilesDir(),cameraRelativePath).delete();cameraRelativePath=null;
        } else if (requestCode == PICK_DOCUMENT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            String mime = getContentResolver().getType(uri);
            if (mime == null || !(mime.equals("application/pdf") || mime.startsWith("image/"))) { toast("Choose a PDF or image file."); return; }
            importDocument(uri, mime, displayName(uri));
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

    /** Reads the text on the first page to suggest the details, then opens the form. */
    private void prepareDocument(String name, String mime, String path) {
        if (isFinishing() || isDestroyed()) return;
        androidx.appcompat.app.AlertDialog progress = showProgress("Reading your document…");
        io.execute(() -> {
            android.graphics.Bitmap preview = DocumentEditor.preview(new File(getFilesDir(), path), mime);
            runOnUiThread(() -> {
                if (preview == null) { openDraft(progress, name, mime, path, "", null); return; }
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(preview, 0))
                        .addOnSuccessListener(result -> openDraft(progress, name, mime, path, result.getText(), preview))
                        .addOnFailureListener(error -> openDraft(progress, name, mime, path, "", preview));
            });
        });
    }

    private void openDraft(androidx.appcompat.app.AlertDialog progress, String name, String mime, String path,
                           String recognizedText, android.graphics.Bitmap preview) {
        if (isFinishing() || isDestroyed()) return;
        progress.dismiss();
        DocumentSuggester.Suggestion guess = DocumentSuggester.suggest(recognizedText);
        DocumentEditor.Draft draft = new DocumentEditor.Draft();
        draft.title = guess.title.isEmpty() ? removeExtension(name) : guess.title;
        draft.suggested = !guess.title.isEmpty();
        if (!guess.category.isEmpty()) draft.category = guess.category;
        draft.expiryIso = guess.expiryIso;
        draft.notes = recognizedText;
        draft.mime = mime;
        draft.path = path;
        draft.memberId = assignedMemberId();
        draft.preview = preview;
        DocumentEditor.show(this, categories, familyMembers, draft, () -> {
            requestNotificationPermission();
            toast("Document saved on this phone.");
        });
    }

    private void editDocument(Document doc) {
        DocumentEditor.Draft draft = new DocumentEditor.Draft();
        draft.existing = doc;
        draft.title = doc.title;
        draft.category = doc.category;
        draft.expiryIso = safe(doc.expiryDate);
        draft.notes = safe(doc.notes);
        draft.mime = doc.mimeType;
        draft.path = doc.relativePath;
        draft.memberId = doc.familyMemberId;
        DocumentEditor.show(this, categories, familyMembers, draft, () -> {
            requestNotificationPermission();
            toast("Changes saved.");
        });
    }

    private void openDocument(Document doc) {
        try {
            DocumentStorage.resolve(this, doc.relativePath);
            startActivity(new Intent(this,DocumentPreviewActivity.class).putExtra("path",doc.relativePath).putExtra("mime",doc.mimeType).putExtra("title",doc.title).putExtra("category",doc.category+" · "+displayFamily(doc.familyMemberId)+(doc.expiryDate==null||doc.expiryDate.isEmpty()?"":" · Expires "+displayDate(doc.expiryDate))));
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
        BottomSheetDialog sheet=new BottomSheetDialog(this);
        LinearLayout content=form();content.setPadding(dp(20),dp(20),dp(20),dp(28));
        content.addView(text(product.name,20,true,R.color.ink));
        if(product.warrantyExpiry!=null&&!product.warrantyExpiry.isEmpty()){
            TextView status=statusBadge(ReminderPlan.daysUntil(product.warrantyExpiry,System.currentTimeMillis()));
            LinearLayout.LayoutParams statusLp=new LinearLayout.LayoutParams(-2,-2);statusLp.topMargin=dp(8);content.addView(status,statusLp);
        }
        addDetail(content,"Brand",safe(product.brand));
        addDetail(content,"Model",safe(product.model));
        addDetail(content,"Purchased",product.purchaseDate==null?"":displayDate(product.purchaseDate));
        addDetail(content,"Warranty ends",product.warrantyExpiry==null?"Not added":displayDate(product.warrantyExpiry));
        addDetail(content,"Belongs to",displayFamily(product.familyMemberId));
        MaterialButton edit=button("Edit");edit.setOnClickListener(v->{sheet.dismiss();showProductDialog(product);});
        content.addView(edit,Ui.below(this,18));
        MaterialButton share=smallButton("Share details");share.setTextSize(15);share.setOnClickListener(v->{sheet.dismiss();shareProductDetails(product);});
        content.addView(share,Ui.below(this,4));
        MaterialButton delete=smallButton("Delete product");delete.setTextSize(15);delete.setTextColor(ContextCompat.getColor(this,R.color.danger));
        delete.setOnClickListener(v->{sheet.dismiss();new MaterialAlertDialogBuilder(this).setTitle("Delete product?").setMessage("Remove "+product.name+" and its warranty details?").setNegativeButton("Cancel",null).setPositiveButton("Delete",(x,y)->DocuVaultDatabase.DATABASE_EXECUTOR.execute(()->database.productDao().delete(product.id))).show();});
        content.addView(delete,Ui.below(this,0));
        sheet.setContentView(scrollable(content));
        sheet.show();
    }

    private void addDetail(LinearLayout parent,String label,String value){
        if(value.isEmpty())return;
        LinearLayout row=horizontal();row.setPadding(0,dp(10),0,0);
        row.addView(text(label,15,false,R.color.muted),new LinearLayout.LayoutParams(0,-2,1));
        row.addView(text(value,15,true,R.color.ink));
        parent.addView(row);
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
            if("All".equals(selectedWarrantyFilter))page.addView(emptyState("No products yet", "Add a product to be told before its warranty ends.","Add product",this::showProductDialog));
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
        showForm(existing==null?"Add product":"Edit product", form, () -> {
            String productName = name.getText().toString().trim();
            if (productName.isEmpty()) return fieldError(name, "Enter a product name");
            String endDisplay = expiry.getText().toString().trim(), purchaseDisplay = purchase.getText().toString().trim();
            String end = endDisplay.isEmpty() ? "" : toIsoDate(endDisplay);
            String purchaseIso = purchaseDisplay.isEmpty() ? "" : toIsoDate(purchaseDisplay);
            if (!purchaseDisplay.isEmpty() && !validDate(purchaseIso)) return fieldError(purchase, "Choose a valid purchase date");
            if (!endDisplay.isEmpty() && !validDate(end)) return fieldError(expiry, "Choose a valid expiry date");
            Product product = new Product(productName, blankToNull(brand.getText().toString()), blankToNull(model.getText().toString()), blankToNull(purchaseIso), blankToNull(end), remindAt.getText().toString().trim(), existing==null?assignedMemberId():existing.familyMemberId);
            DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> {
                if(existing==null)database.productDao().insert(product);
                else{product.id=existing.id;database.productDao().update(product);}
            });
            requestNotificationPermission();
            toast(existing==null?"Product saved.":"Product updated.");
            return true;
        });
    }

    private void renderReminders() {
        if (currentScreen != null) contentContainer.removeView(currentScreen);
        ScrollView scroll = section("reminders", "Upcoming", "Every expiry date and reminder in one place.");
        LinearLayout page = pageOf(scroll);
        android.widget.HorizontalScrollView filterScroll=new android.widget.HorizontalScrollView(this);filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filterRow=horizontal();filterScroll.addView(filterRow);
        for(String filter:new String[]{"All","Documents","Warranties","Reminders"})
            addFilterChip(filterRow,filter,selectedUpcomingFilter.equals(filter),()->{selectedUpcomingFilter=filter;renderReminders();});
        page.addView(filterScroll,Ui.below(this,12));

        List<Attention> overdue=new ArrayList<>(),soon=new ArrayList<>(),later=new ArrayList<>();
        for(Attention item:datedItems()){
            if(!"All".equals(selectedUpcomingFilter)&&!selectedUpcomingFilter.equals(item.group))continue;
            (item.days<0?overdue:item.days<=30?soon:later).add(item);
        }
        addAttentionGroup(page,"Overdue and expired",overdue);
        addAttentionGroup(page,"Next 30 days",soon);
        addAttentionGroup(page,"Later",later);
        boolean anyDone=false;
        if("All".equals(selectedUpcomingFilter)||"Reminders".equals(selectedUpcomingFilter)){
            for(Reminder reminder:reminders){
                if(!reminder.completed||!forSelectedMember(reminder.familyMemberId))continue;
                if(!anyDone){page.addView(sectionLabel("Completed"));anyDone=true;}
                page.addView(listRow(R.drawable.ic_calendar,R.color.muted,R.drawable.bg_icon_blue,reminder.title,"Done · "+displayDate(reminder.reminderDate),null,()->showReminderActions(reminder)));
            }
        }
        if(overdue.isEmpty()&&soon.isEmpty()&&later.isEmpty()&&!anyDone)
            page.addView(emptyState("Nothing here yet","Expiry dates and reminders you add will show up here.","Add reminder",this::showReminderDialog));
    }

    private void addAttentionGroup(LinearLayout page,String label,List<Attention> items){
        if(items.isEmpty())return;
        page.addView(sectionLabel(label));
        for(Attention item:items){
            View row=attentionRow(item);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);
            page.addView(row,lp);
        }
    }

    private void showReminderActions(Reminder reminder){
        String completeAction=reminder.completed?"Mark as upcoming":"Mark completed";
        new MaterialAlertDialogBuilder(this).setTitle(reminder.title).setItems(new String[]{"Edit",completeAction,"Delete"},(dialog,which)->{
            if(which==0)showReminderDialog(reminder);
            else if(which==1){Reminder updated=new Reminder(reminder.title,reminder.reminderDate,reminder.reminderTime,reminder.familyMemberId,!reminder.completed);updated.id=reminder.id;DocuVaultDatabase.DATABASE_EXECUTOR.execute(()->{database.reminderDao().update(updated);});}
            else new MaterialAlertDialogBuilder(this).setMessage("Delete this reminder?").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->DocuVaultDatabase.DATABASE_EXECUTOR.execute(()->database.reminderDao().delete(reminder.id))).show();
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
        showForm(existing==null?"Add reminder":"Edit reminder", form, () -> {
            String reminderTitle = title.getText().toString().trim(), dayDisplay = date.getText().toString().trim();
            String day = dayDisplay.isEmpty() ? "" : toIsoDate(dayDisplay);
            if (reminderTitle.isEmpty()) return fieldError(title, "Enter what to remind you about");
            if (!validDate(day)) return fieldError(date, "Choose a date");
            Reminder reminder = new Reminder(reminderTitle, day, time.getText().toString().trim(), existing==null?assignedMemberId():existing.familyMemberId, existing!=null&&existing.completed);
            DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> {
                if(existing==null)database.reminderDao().insert(reminder);
                else{reminder.id=existing.id;database.reminderDao().update(reminder);}
            });
            requestNotificationPermission(); toast(existing==null?"Reminder saved.":"Reminder updated.");
            return true;
        });
    }

    private interface FormSave { boolean save(); }

    /** A form that stays open, with what was typed, until it saves or is cancelled. */
    private void showForm(String title, LinearLayout form, FormSave onSave) { showForm(title, form, onSave, null); }

    private void showForm(String title, LinearLayout form, FormSave onSave, Runnable onClose) {
        androidx.appcompat.app.AlertDialog alert = new MaterialAlertDialogBuilder(this).setTitle(title)
                .setView(scrollable(form)).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        alert.setCanceledOnTouchOutside(false);
        if (onClose != null) alert.setOnDismissListener(dialog -> onClose.run());
        alert.setOnShowListener(dialog -> alert.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(button -> { if (onSave.save()) alert.dismiss(); }));
        alert.show();
    }

    /** Marks the field and explains the problem; returns false so the form stays open. */
    private boolean fieldError(EditText field, String message) {
        field.setError(message);
        field.requestRectangleOnScreen(new android.graphics.Rect(0, 0, field.getWidth(), field.getHeight()));
        toast(message);
        return false;
    }

    private ScrollView scrollable(View content) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        return scroll;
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
        page.addView(sectionLabel("Security and backup"));
        page.addView(dataRow("App lock", AppLock.isEnabled(this) ? "On · fingerprint, face or screen lock" : "Off · tap to protect your documents", this::toggleAppLock));
        page.addView(dataRow("Back up my data", "Save everything to one password-protected file", this::startBackup));
        page.addView(dataRow("Restore from backup", "Bring back documents from a backup file", this::startRestore));
        page.addView(sectionLabel("Preferences"));
        page.addView(dataRow("Appearance", "Choose light or dark display", () -> new MaterialAlertDialogBuilder(this).setTitle("Appearance").setItems(new String[]{"System default", "Light", "Dark"}, (d,w) -> {
            int mode = w == 0 ? AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM : (w == 1 ? AppCompatDelegate.MODE_NIGHT_NO : AppCompatDelegate.MODE_NIGHT_YES);
            getPreferences(MODE_PRIVATE).edit().putInt("night_mode", mode).apply(); AppCompatDelegate.setDefaultNightMode(mode);
        }).show()));
        page.addView(sectionLabel("Notifications"));
        page.addView(dataRow("Notifications", notificationStatus(), this::openNotificationSettings));
        page.addView(dataRow("Send a test notification", "Check that DocuVault notifications can reach this device", this::testNotification));
        page.addView(dataRow("Expiry alerts", expiryScheduleLabel(getPreferences(MODE_PRIVATE).getInt("expiry_stage_option",0)), this::showExpiryScheduleDialog));
        page.addView(sectionLabel("People and categories"));
        page.addView(dataRow("Document categories", categories.size()+" "+(categories.size()==1?"category":"categories")+" · Manage categories", this::showCategoryManager));
        page.addView(dataRow("Family members", familyMembers.size() + " people on this device", this::showFamilyPicker));
        page.addView(sectionLabel("About"));
        page.addView(dataRow("Check for Updates", "Current version "+installedVersionName()+" · Check GitHub for a newer APK", () -> checkForUpdates(true)));
        page.addView(dataRow("About DocuVault", "Documents and reminders stay on this device. Sharing only happens when you choose Share.", () -> new MaterialAlertDialogBuilder(this).setTitle("About DocuVault").setMessage("DocuVault keeps your documents in this app’s private storage. Uninstalling the app removes them, so use Back up my data in Settings and keep the file somewhere safe.").setPositiveButton("Got it", null).show()));
        TextView storage=text("Storage used by saved files: "+storageUsage(),12,false,R.color.muted);LinearLayout.LayoutParams storageLp=new LinearLayout.LayoutParams(-1,-2);storageLp.topMargin=dp(10);storage.setPadding(dp(4),dp(5),dp(4),dp(14));page.addView(storage,storageLp);
    }

    private void toggleAppLock() {
        boolean enabled = AppLock.isEnabled(this);
        if (!AppLock.isAvailable(this)) {
            new MaterialAlertDialogBuilder(this).setTitle("Set up a screen lock first")
                    .setMessage("App lock uses your phone's fingerprint, face, PIN or pattern.")
                    .setNegativeButton("Later", null).setPositiveButton("Open settings", (d, w) -> {
                        try { startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)); }
                        catch (ActivityNotFoundException error) { toast("Open your phone's security settings."); }
                    }).show();
            return;
        }
        new androidx.biometric.BiometricPrompt(this, ContextCompat.getMainExecutor(this), new androidx.biometric.BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(androidx.biometric.BiometricPrompt.AuthenticationResult result) {
                AppLock.setEnabled(MainActivity.this, !enabled);
                AppLock.markUnlocked();
                AppLock.applyPrivacy(MainActivity.this);
                if (isScreen("settings")) renderSettings();
                toast(enabled ? "App lock is off." : "App lock is on.");
            }
        }).authenticate(new androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                .setTitle(enabled ? "Turn off app lock" : "Turn on app lock")
                .setAllowedAuthenticators(AppLock.AUTHENTICATORS).build());
    }

    private androidx.appcompat.app.AlertDialog showProgress(String message) {
        LinearLayout content=horizontal();content.setGravity(Gravity.CENTER_VERTICAL);content.setPadding(dp(24),dp(24),dp(24),dp(24));
        content.addView(new android.widget.ProgressBar(this),new LinearLayout.LayoutParams(dp(32),dp(32)));
        TextView label=text(message,15,false,R.color.ink);LinearLayout.LayoutParams labelLp=new LinearLayout.LayoutParams(-2,-2);labelLp.leftMargin=dp(16);content.addView(label,labelLp);
        return new MaterialAlertDialogBuilder(this).setView(content).setCancelable(false).show();
    }

    private void showMessage(String title, String message) {
        if (isFinishing() || isDestroyed()) return;
        new MaterialAlertDialogBuilder(this).setTitle(title).setMessage(message).setPositiveButton("OK", null).show();
    }

    private void startBackup() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream")
                .putExtra(Intent.EXTRA_TITLE, "DocuVault-" + today() + ".dvbackup");
        try { startActivityForResult(intent, EXPORT_BACKUP); }
        catch (ActivityNotFoundException error) { toast("This phone has no file picker."); }
    }

    private void startRestore() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try { startActivityForResult(intent, RESTORE_BACKUP); }
        catch (ActivityNotFoundException error) { toast("This phone has no file picker."); }
    }

    private EditText passwordField(String hint) {
        EditText field = field(hint, "");
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return field;
    }

    private void askBackupPassword(Uri target) {
        LinearLayout form = form();
        form.addView(text("You need this password to restore. It cannot be recovered if you forget it.", 14, false, R.color.muted));
        EditText first = passwordField("Password (at least 8 characters)"), second = passwordField("Type it again");
        form.addView(first); form.addView(second);
        boolean[] started = {false};
        // The picker has already created the file, so remove it if the user gives up.
        Runnable discard = () -> {
            try { android.provider.DocumentsContract.deleteDocument(getContentResolver(), target); }
            catch (Exception ignored) { }
        };
        showForm("Protect your backup", form, () -> {
            String password = first.getText().toString();
            if (password.length() < 8) return fieldError(first, "Use at least 8 characters");
            if (!password.equals(second.getText().toString())) return fieldError(second, "The passwords do not match");
            started[0] = true;
            runBackup(target, password.toCharArray(), discard);
            return true;
        }, () -> { if (!started[0]) discard.run(); });
    }

    private void runBackup(Uri target, char[] password, Runnable discard) {
        androidx.appcompat.app.AlertDialog progress = showProgress("Creating your backup…");
        android.content.Context app = getApplicationContext();
        io.execute(() -> {
            try {
                int missing = BackupManager.export(app, target, password);
                runOnUiThread(() -> { progress.dismiss(); showMessage("Backup saved",
                        "Keep the file somewhere safe, away from this phone."
                        + (missing == 0 ? "" : "\n\n" + missing + " document(s) had no file and only their details were saved.")); });
            } catch (Exception | OutOfMemoryError error) {
                android.util.Log.w("DocuVaultBackup", "Backup failed", error);
                discard.run();
                runOnUiThread(() -> { progress.dismiss(); showMessage("Backup failed", "Check the free space and try again."); });
            } finally { java.util.Arrays.fill(password, '\0'); }
        });
    }

    private void askRestorePassword(Uri source) {
        LinearLayout form = form();
        form.addView(text("Restoring replaces everything now in DocuVault with the contents of the backup.", 14, false, R.color.danger));
        EditText field = passwordField("Backup password");
        form.addView(field);
        showForm("Restore backup", form, () -> {
            if (field.getText().length() == 0) return fieldError(field, "Enter the password");
            runRestore(source, field.getText().toString().toCharArray());
            return true;
        });
    }

    private void runRestore(Uri source, char[] password) {
        androidx.appcompat.app.AlertDialog progress = showProgress("Restoring…");
        android.content.Context app = getApplicationContext();
        io.execute(() -> {
            try {
                int count = BackupManager.restore(app, source, password);
                runOnUiThread(() -> {
                    selectedCategory = "All"; favoritesOnly = false; saveSelectedMember(0);
                    progress.dismiss();
                    syncReminders();
                    requestNotificationPermission();
                    showMessage("Restore complete", count + (count == 1 ? " document" : " documents") + " restored.");
                });
            } catch (Exception | OutOfMemoryError error) {
                android.util.Log.w("DocuVaultBackup", "Restore failed", error);
                String reason = error instanceof IOException && error.getMessage() != null ? error.getMessage() : "That file could not be restored.";
                runOnUiThread(() -> { progress.dismiss(); showMessage("Nothing was changed", reason); });
            } finally { java.util.Arrays.fill(password, '\0'); }
        });
    }

    /** Shown once, to someone with an empty vault. */
    private void maybeShowWelcome() {
        if (getPreferences(MODE_PRIVATE).getBoolean("welcome_done", false)) return;
        getPreferences(MODE_PRIVATE).edit().putBoolean("welcome_done", true).apply();
        if (!documents.isEmpty()) return;
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout content = form();
        content.setPadding(dp(20), dp(24), dp(20), dp(28));
        content.addView(text("Welcome to DocuVault", 22, true, R.color.ink));
        content.addView(listRow(R.drawable.ic_scan, R.color.icon_foreground, R.drawable.bg_icon_blue, "Scan and save", "Details are suggested for you", null, () -> { sheet.dismiss(); showAddSheet(); }));
        content.addView(listRow(R.drawable.ic_bell, R.color.icon_foreground, R.drawable.bg_icon_amber, "Never miss a date", "Alerts before things expire", null, () -> { sheet.dismiss(); showAddSheet(); }));
        content.addView(listRow(R.drawable.ic_shield, R.color.icon_foreground, R.drawable.bg_icon_teal, "Private on your phone", "Turn on app lock", null, () -> { sheet.dismiss(); toggleAppLock(); }));
        MaterialButton start = button("Get started");
        start.setOnClickListener(v -> sheet.dismiss());
        content.addView(start, Ui.below(this, 18));
        sheet.setContentView(scrollable(content));
        sheet.show();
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
    private String expiryScheduleLabel(int option){
        StringBuilder days=new StringBuilder();
        int[] stages=ReminderPlan.expiryStages(option);
        for(int i=0;i<stages.length-1;i++)days.append(i==0?"":i==stages.length-2?" and ":", ").append(stages[i]);
        return days+(stages.length==2?" day":" days")+" before, and on the day";
    }
    private void showExpiryScheduleDialog(){
        String[] options={expiryScheduleLabel(0),expiryScheduleLabel(1),expiryScheduleLabel(2)};
        new MaterialAlertDialogBuilder(this).setTitle("Expiry alerts").setSingleChoiceItems(options,getPreferences(MODE_PRIVATE).getInt("expiry_stage_option",0),(dialog,which)->{
            getPreferences(MODE_PRIVATE).edit().putInt("expiry_stage_option",which).apply();
            syncReminders();dialog.dismiss();renderSettings();
        }).setNegativeButton("Cancel",null).show();
    }
    @Override protected void onResume(){super.onResume();if(isScreen("settings"))renderSettings();if(currentScreen==null&&homeScroll!=null)renderHomeAttention();if(pendingUpdatePrompt!=null){GitHubUpdateChecker.Release release=pendingUpdatePrompt;pendingUpdatePrompt=null;showAvailableUpdate(release);}if(waitingForInstallPermission){waitingForInstallPermission=false;if(canInstallPackages())installPendingUpdate();else{pendingInstallPath=null;new MaterialAlertDialogBuilder(this).setTitle("Installation permission needed").setMessage("Allow DocuVault to install updates in Android settings, then check for the update again.").setPositiveButton("Got it",null).show();}}}

    private String storageUsage() {
        File dir = new File(getFilesDir(), "documents"); long bytes = folderSize(dir);
        if (bytes < 1024) return bytes + " B"; if (bytes < 1024*1024) return (bytes/1024) + " KB"; return String.format(Locale.getDefault(), "%.1f MB", bytes/(1024.0*1024.0));
    }
    private long folderSize(File f) { if (!f.exists()) return 0; if (f.isFile()) return f.length(); long n=0; File[] children=f.listFiles(); if(children!=null) for(File c:children)n+=folderSize(c); return n; }

    private void renderHomeRecent() {
        LinearLayout list=findViewById(R.id.homeRecentList);
        if(list==null)return;
        list.removeAllViews();
        int shown=0;
        for(Document doc:documents){
            if(!forSelectedMember(doc.familyMemberId))continue;
            list.addView(listRow(documentTypeIcon(doc),R.color.icon_foreground,R.drawable.bg_icon_blue,doc.title,doc.category+" · "+displayFamily(doc.familyMemberId),null,()->openDocument(doc)));
            if(++shown==3)break;
        }
        if(shown==0)list.addView(emptyState("Your documents start here","Scan an ID, a policy or a bill to begin.","Add document",this::showAddSheet));
    }

    /** One dated item shown on Home. */
    private static final class Attention {
        final int days, icon; final String group, title, detail, badge; final Runnable open;
        Attention(String group,int days,int icon,String title,String detail,String badge,Runnable open){this.group=group;this.days=days;this.icon=icon;this.title=title;this.detail=detail;this.badge=badge;this.open=open;}
    }

    private boolean forSelectedMember(long memberId){return selectedMemberId==0||memberId==selectedMemberId;}

    /** Everything dated, soonest first: documents, warranties and reminders together. */
    private List<Attention> datedItems(){
        long now=System.currentTimeMillis();
        List<Attention> items=new ArrayList<>();
        for(Document d:documents){
            if(!forSelectedMember(d.familyMemberId)||d.expiryDate==null||d.expiryDate.isEmpty())continue;
            int days=ReminderPlan.daysUntil(d.expiryDate,now);
            items.add(new Attention("Documents",days,R.drawable.ic_document,d.title,"Document · "+(days<0?"expired ":"expires ")+displayDate(d.expiryDate),days<0?"Expired":null,()->openDocument(d)));
        }
        for(Product p:products){
            if(!forSelectedMember(p.familyMemberId)||p.warrantyExpiry==null||p.warrantyExpiry.isEmpty())continue;
            int days=ReminderPlan.daysUntil(p.warrantyExpiry,now);
            items.add(new Attention("Warranties",days,R.drawable.ic_warranty,p.name,"Warranty · "+(days<0?"ended ":"ends ")+displayDate(p.warrantyExpiry),days<0?"Expired":null,()->showProductActions(p)));
        }
        for(Reminder r:reminders){
            if(r.completed||!forSelectedMember(r.familyMemberId))continue;
            int days=ReminderPlan.daysUntil(r.reminderDate,now);
            items.add(new Attention("Reminders",days,R.drawable.ic_calendar,r.title,"Reminder · "+displayDate(r.reminderDate),days<0?"Overdue":null,()->showReminderActions(r)));
        }
        Collections.sort(items,(a,b)->Integer.compare(a.days,b.days));
        return items;
    }

    private void renderHomeAttention(){
        LinearLayout list=findViewById(R.id.homeAttentionList);
        if(list==null)return;
        list.removeAllViews();
        List<Attention> all=datedItems(),due=new ArrayList<>();
        // A warranty that ended over a month ago no longer needs action.
        for(Attention item:all)if(item.days<=30&&!(item.group.equals("Warranties")&&item.days<-30))due.add(item);
        if(due.isEmpty()){
            Attention upcoming=null;
            for(Attention item:all)if(item.days>30){upcoming=item;break;}
            String next=upcoming==null?"Add an expiry date or a reminder and it will show up here."
                    :"Next: "+upcoming.title+" "+ReminderPlan.relativeDay(upcoming.days)+".";
            list.addView(emptyState("All clear for the next 30 days",next));
            return;
        }
        int limit=showAllAttention?due.size():Math.min(3,due.size());
        for(int i=0;i<limit;i++)list.addView(attentionRow(due.get(i)));
        if(due.size()>3){
            MaterialButton more=smallButton(showAllAttention?"Show less":"Show all "+due.size());
            more.setTextSize(14);more.setMinHeight(dp(48));
            more.setOnClickListener(v->{showAllAttention=!showAllAttention;renderHomeAttention();});
            list.addView(more,new LinearLayout.LayoutParams(-1,-2));
        }
    }

    private View attentionRow(Attention item){
        boolean urgent=item.days<=0,later=item.days>30;
        int tone=urgent?R.color.danger:later?R.color.teal:R.color.amber;
        int background=urgent?R.drawable.bg_status_danger:later?R.drawable.bg_status_teal:R.drawable.bg_status_amber;
        String due=item.badge!=null?item.badge:item.days==0?"Today":item.days==1?"Tomorrow":item.days+" days";
        View row=listRow(item.icon,tone,background,item.title,item.detail,badge(due,tone,background),item.open);
        row.setContentDescription(item.title+", "+item.detail+", "+due);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);row.setLayoutParams(lp);return row;
    }

    private String greetingText(){
        int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return hour<12?"Good morning":hour<18?"Good afternoon":"Good evening";
    }

    private void showDatePicker(EditText output) {
        Calendar cal=Calendar.getInstance();
        DatePickerDialog picker=new DatePickerDialog(this,(view,y,m,d)->{output.setError(null);output.setText(String.format(Locale.US,"%02d/%02d/%04d",d,m+1,y));},cal.get(Calendar.YEAR),cal.get(Calendar.MONTH),cal.get(Calendar.DAY_OF_MONTH));
        picker.setButton(android.content.DialogInterface.BUTTON_NEUTRAL,"Clear",(dialog,which)->{output.setError(null);output.setText("");});
        picker.show();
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

    private void checkSelectedMember() {
        if(selectedMemberId==0||familyMembers.isEmpty())return;
        for(FamilyMember member:familyMembers)if(member.id==selectedMemberId)return;
        saveSelectedMember(0);
    }

    private void renderMemberChips() {
        LinearLayout row=findViewById(R.id.homeMemberChips);
        if(row==null)return;
        row.removeAllViews();
        addMemberChip(row,"Everyone",0);
        for(FamilyMember member:familyMembers)addMemberChip(row,member.name,member.id);
        Chip add=Ui.chip(this,"+ Add",false);
        add.setContentDescription("Add family member");
        add.setOnClickListener(v->showAddFamilyMember());
        row.addView(add);
    }

    private void addMemberChip(LinearLayout row,String name,long id){
        Chip chip=Ui.chip(this,name,selectedMemberId==id);
        chip.setOnClickListener(v->{saveSelectedMember(id);showHome();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.rightMargin=dp(8);row.addView(chip,lp);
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

    private void saveSelectedMember(long id){selectedMemberId=id;getPreferences(MODE_PRIVATE).edit().putLong("selected_member_id",id).apply();}

    private TextView sectionLabel(String value){TextView label=text(value,13,true,R.color.muted);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(18);lp.bottomMargin=dp(2);label.setLayoutParams(lp);return label;}
    private int settingIcon(String title){String value=title.toLowerCase(Locale.ROOT);if(value.contains("lock")||value.contains("back"))return R.drawable.ic_shield;if(value.contains("notification"))return R.drawable.ic_bell;if(value.contains("reminder")||value.contains("expiry"))return R.drawable.ic_calendar;if(value.contains("family")||value.contains("people"))return R.drawable.ic_member;if(value.contains("categor"))return R.drawable.ic_folder;if(value.contains("about"))return R.drawable.ic_vault;return R.drawable.ic_settings;}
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
            openTab(R.id.nav_home);
        } else super.onBackPressed();
    }
}
