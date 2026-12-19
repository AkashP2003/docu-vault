package com.docuvault;

import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.docuvault.data.entity.FamilyMember;
import com.docuvault.viewmodel.FamilyMemberViewModel;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;

/** Hosts DocuVault's first dashboard. Feature screens are added in later implementation phases. */
public class MainActivity extends AppCompatActivity {
    private FamilyMemberViewModel familyViewModel;
    private List<FamilyMember> familyMembers = new ArrayList<>();
    private long selectedMemberId;
    private MaterialButton memberButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        familyViewModel = new ViewModelProvider(this).get(FamilyMemberViewModel.class);
        memberButton = findViewById(R.id.memberButton);
        selectedMemberId = getPreferences(MODE_PRIVATE).getLong("selected_member_id", 0L);
        familyViewModel.getMembers().observe(this, members -> {
            familyMembers = members == null ? new ArrayList<>() : members;
            updateMemberLabel();
        });
        memberButton.setOnClickListener(view -> showFamilyPicker());
    }

    private void updateMemberLabel() {
        if (selectedMemberId == 0L) {
            memberButton.setText("Everyone");
            return;
        }
        for (FamilyMember member : familyMembers) {
            if (member.id == selectedMemberId) {
                memberButton.setText(member.name);
                return;
            }
        }
        selectedMemberId = 0L;
        memberButton.setText("Everyone");
    }

    private void showFamilyPicker() {
        List<String> options = new ArrayList<>();
        options.add("Everyone");
        for (FamilyMember member : familyMembers) options.add(member.name);
        options.add("+ Add family member");

        new MaterialAlertDialogBuilder(this)
                .setTitle("Family members")
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    if (which == options.size() - 1) {
                        showAddFamilyMember();
                    } else if (which == 0) {
                        saveSelectedMember(0L);
                    } else {
                        saveSelectedMember(familyMembers.get(which - 1).id);
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showAddFamilyMember() {
        EditText input = new EditText(this);
        input.setHint("Name");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setPadding(padding, 0, padding, 0);
        container.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new MaterialAlertDialogBuilder(this)
                .setTitle("Add family member")
                .setMessage("Keep each person’s documents easy to find.")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Add", (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) familyViewModel.addMember(name);
                })
                .show();
    }

    private void saveSelectedMember(long memberId) {
        selectedMemberId = memberId;
        getPreferences(MODE_PRIVATE).edit().putLong("selected_member_id", memberId).apply();
        updateMemberLabel();
    }
}
