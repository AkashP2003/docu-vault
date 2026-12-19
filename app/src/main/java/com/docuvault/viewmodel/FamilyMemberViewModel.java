package com.docuvault.viewmodel;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import com.docuvault.data.database.DocuVaultDatabase;
import com.docuvault.data.entity.FamilyMember;
import com.docuvault.data.repository.FamilyMemberRepository;
import java.util.List;

public class FamilyMemberViewModel extends AndroidViewModel {
    private final FamilyMemberRepository repository;
    private final LiveData<List<FamilyMember>> members;

    public FamilyMemberViewModel(@NonNull Application application) {
        super(application);
        DocuVaultDatabase database = DocuVaultDatabase.getInstance(application);
        repository = new FamilyMemberRepository(database.familyMemberDao(), DocuVaultDatabase.DATABASE_EXECUTOR);
        members = repository.observeMembers();
    }

    public LiveData<List<FamilyMember>> getMembers() { return members; }
    public void addMember(String name) { repository.addMember(name); }
    public void renameMember(long id, String name) { repository.renameMember(id, name); }
    public void removeMember(long id) { repository.removeMember(id); }
}
