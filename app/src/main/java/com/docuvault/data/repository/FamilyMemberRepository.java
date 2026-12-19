package com.docuvault.data.repository;

import androidx.lifecycle.LiveData;
import com.docuvault.data.dao.FamilyMemberDao;
import com.docuvault.data.entity.FamilyMember;
import java.util.List;
import java.util.concurrent.Executor;

public class FamilyMemberRepository {
    private final FamilyMemberDao dao;
    private final Executor executor;

    public FamilyMemberRepository(FamilyMemberDao dao, Executor executor) {
        this.dao = dao;
        this.executor = executor;
    }

    public LiveData<List<FamilyMember>> observeMembers() { return dao.observeAll(); }

    public void addMember(String name) {
        executor.execute(() -> dao.insert(new FamilyMember(name.trim(), System.currentTimeMillis())));
    }

    public void renameMember(long id, String name) {
        executor.execute(() -> {
            FamilyMember member = dao.findById(id);
            if (member != null && !"My Documents".equals(member.name)) {
                member.name = name.trim();
                dao.update(member);
            }
        });
    }

    public void removeMember(long id) { executor.execute(() -> dao.deleteNonDefault(id)); }
}
