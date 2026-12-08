package com.beemdevelopment.aegis.vault;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import androidx.test.core.app.ApplicationProvider;

import com.beemdevelopment.aegis.util.Cloner;
import com.beemdevelopment.aegis.vectors.VaultEntries;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@RunWith(RobolectricTestRunner.class)
public class VaultRepositoryTest {
    private VaultRepository _vault;
    private List<VaultEntry> _entries;

    @Before
    public void before() {
        _vault = new VaultRepository(ApplicationProvider.getApplicationContext(), new Vault(), null);
        _entries = VaultEntries.get();
        for (VaultEntry entry : _entries.subList(0, 5)) {
            _vault.addEntry(entry);
        }
    }

    @Test
    public void testRestoreEntries() {
        // restoring a copy of the entries undoes removals and additions, including the order
        List<VaultEntry> oldEntries = new ArrayList<>(_vault.getEntries());
        _vault.removeEntry(_entries.get(1));
        _vault.removeEntry(_entries.get(3));
        _vault.addEntry(_entries.get(5));
        assertEntries(_entries.get(0), _entries.get(2), _entries.get(4), _entries.get(5));
        _vault.restoreEntries(oldEntries);
        assertEntries(_entries.get(0), _entries.get(1), _entries.get(2), _entries.get(3), _entries.get(4));
        for (VaultEntry entry : oldEntries) {
            assertSame(entry, _vault.getEntryByUUID(entry.getUUID()));
        }

        // also if an entry was replaced with an edited copy
        VaultEntry newEntry = Cloner.clone(_entries.get(4));
        newEntry.setName("changed");
        _vault.replaceEntry(newEntry);
        assertSame(newEntry, _vault.getEntryByUUID(newEntry.getUUID()));
        _vault.restoreEntries(oldEntries);
        assertEntries(_entries.get(0), _entries.get(1), _entries.get(2), _entries.get(3), _entries.get(4));
        assertSame(_entries.get(4), _vault.getEntryByUUID(newEntry.getUUID()));

        // restoring the current entries of the vault is a no-op
        _vault.restoreEntries(_vault.getEntries());
        assertEntries(_entries.get(0), _entries.get(1), _entries.get(2), _entries.get(3), _entries.get(4));

        // groups are left alone
        VaultGroup group = new VaultGroup("group");
        _vault.addGroup(group);
        _vault.restoreEntries(Collections.emptyList());
        assertEntries();
        assertEquals(Collections.singletonList(group), new ArrayList<>(_vault.getGroups()));
    }

    private void assertEntries(VaultEntry... expected) {
        List<UUID> expectedUuids = Arrays.stream(expected)
                .map(VaultEntry::getUUID)
                .collect(Collectors.toList());
        List<UUID> actualUuids = _vault.getEntries().stream()
                .map(VaultEntry::getUUID)
                .collect(Collectors.toList());
        assertEquals(expectedUuids, actualUuids);
    }
}
