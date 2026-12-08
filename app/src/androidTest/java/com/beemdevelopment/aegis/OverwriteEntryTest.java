package com.beemdevelopment.aegis;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.openActionBarOverflowOrOptionsMenu;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.longClick;
import static androidx.test.espresso.action.ViewActions.pressBack;
import static androidx.test.espresso.action.ViewActions.typeText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isRoot;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.contrib.RecyclerViewActions;
import androidx.test.espresso.matcher.RootMatchers;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.beemdevelopment.aegis.crypto.CryptoUtils;
import com.beemdevelopment.aegis.encoding.Base32;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.rules.ScreenshotTestRule;
import com.beemdevelopment.aegis.ui.MainActivity;
import com.beemdevelopment.aegis.ui.views.EntryAdapter;
import com.beemdevelopment.aegis.vault.Vault;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultRepository;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import dagger.hilt.android.testing.HiltAndroidTest;

@RunWith(AndroidJUnit4.class)
@HiltAndroidTest
@LargeTest
public class OverwriteEntryTest extends AegisTest {
    @Rule
    public final ScreenshotTestRule screenshotRule = new ScreenshotTestRule();

    @Before
    public void before() {
        initPlainVault();
    }

    @Test
    public void testOverwriteSingleEntry() throws Exception {
        VaultEntry target = new ArrayList<>(_vaultManager.getVault().getEntries()).get(1);
        List<VaultEntry> oldEntries = new ArrayList<>(_vaultManager.getVault().getEntries());
        byte[] secret = CryptoUtils.generateRandomBytes(20);

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            enterNewEntry(target, secret);
            confirmOverwrite(target, 1);
            assertOverwritten(scenario, oldEntries, target, secret);
        }
    }

    @Test
    public void testOverwriteMultipleEntries() throws Exception {
        // Add a second entry with the same name and issuer to the end of the vault
        VaultRepository vault = _vaultManager.getVault();
        VaultEntry target = new ArrayList<>(vault.getEntries()).get(1);
        vault.addEntry(generateEntry(TotpInfo.class, target.getName(), target.getIssuer()));
        _vaultManager.save();
        List<VaultEntry> oldEntries = new ArrayList<>(vault.getEntries());
        byte[] secret = CryptoUtils.generateRandomBytes(20);

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            enterNewEntry(target, secret);
            confirmOverwrite(target, 2);
            assertOverwritten(scenario, oldEntries, target, secret);
        }
    }

    @Test
    public void testOverwriteFailedSave() throws Exception {
        VaultRepository vault = _vaultManager.getVault();
        List<VaultEntry> oldEntries = new ArrayList<>(vault.getEntries());
        VaultEntry target = oldEntries.get(1);
        byte[] secret = CryptoUtils.generateRandomBytes(20);

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            enterNewEntry(target, secret);

            // Make saving the vault fail by putting a directory in the place of the
            // temporary file that the vault is written to
            File blocker = new File(getApp().getFilesDir(), VaultRepository.FILENAME + ".new");
            assertTrue(blocker.mkdir());
            try {
                confirmOverwrite(target, 1);
            } finally {
                assertTrue(blocker.delete());
            }

            // Since saving failed, we should still be on the edit screen and the vault
            // should be unchanged, both in memory and on disk
            onView(withId(R.id.action_save)).check(matches(isDisplayed()));
            List<VaultEntry> entries = new ArrayList<>(vault.getEntries());
            assertEquals(oldEntries.size(), entries.size());
            for (int i = 0; i < oldEntries.size(); i++) {
                assertSame(oldEntries.get(i), entries.get(i));
            }
            assertEquals(uuids(oldEntries), uuids(readEntriesFromDisk()));

            // Trying again should bring up the duplicate sheet again, and succeed this time
            onView(withId(R.id.action_save)).perform(click());
            confirmOverwrite(target, 1);
            assertOverwritten(scenario, oldEntries, target, secret);
        }
    }

    @Test
    public void testOverwriteFromDiscardDialog() throws Exception {
        VaultRepository vault = _vaultManager.getVault();
        List<VaultEntry> oldEntries = new ArrayList<>(vault.getEntries());
        VaultEntry target = oldEntries.get(1);
        byte[] secret = CryptoUtils.generateRandomBytes(20);

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            // Leave the edit screen without saving and choose to save in the discard dialog
            fillNewEntry(target, secret);
            onView(isRoot()).perform(pressBack());
            onView(withText(R.string.discard_changes)).inRoot(RootMatchers.isDialog()).check(matches(isDisplayed()));
            onView(withId(android.R.id.button1)).perform(click());

            // That should not have added a duplicate behind the user's back
            assertEquals(uuids(oldEntries), uuids(new ArrayList<>(vault.getEntries())));

            // The duplicate sheet should be shown instead, like when tapping the save button
            confirmOverwrite(target, 1);
            assertOverwritten(scenario, oldEntries, target, secret);
        }
    }

    @Test
    public void testAddFailedSave() throws Exception {
        VaultRepository vault = _vaultManager.getVault();
        List<VaultEntry> oldEntries = new ArrayList<>(vault.getEntries());
        VaultEntry target = generateEntry(TotpInfo.class, "Unique", "Test");
        byte[] secret = target.getInfo().getSecret();

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            fillNewEntry(target, secret);

            // Make saving the vault fail, see testOverwriteFailedSave
            File blocker = new File(getApp().getFilesDir(), VaultRepository.FILENAME + ".new");
            assertTrue(blocker.mkdir());
            try {
                onView(withId(R.id.action_save)).perform(click());
            } finally {
                assertTrue(blocker.delete());
            }

            // Since saving failed, we should still be on the edit screen and the new entry
            // should not have been left behind in memory
            onView(withId(R.id.action_save)).check(matches(isDisplayed()));
            List<VaultEntry> entries = new ArrayList<>(vault.getEntries());
            assertEquals(oldEntries.size(), entries.size());
            for (int i = 0; i < oldEntries.size(); i++) {
                assertSame(oldEntries.get(i), entries.get(i));
            }
            assertEquals(uuids(oldEntries), uuids(readEntriesFromDisk()));

            // Trying again through the discard dialog should save the entry, without
            // treating it as a duplicate of itself
            onView(isRoot()).perform(pressBack());
            onView(withText(R.string.discard_changes)).inRoot(RootMatchers.isDialog()).check(matches(isDisplayed()));
            onView(withId(android.R.id.button1)).perform(click());

            entries = new ArrayList<>(vault.getEntries());
            assertEquals(oldEntries.size() + 1, entries.size());
            assertEquals(uuids(oldEntries), uuids(entries.subList(0, oldEntries.size())));
            VaultEntry newEntry = entries.get(oldEntries.size());
            assertTrue(newEntry.hasSameNameAndIssuer(target));
            assertArrayEquals(secret, newEntry.getInfo().getSecret());
            assertEquals(uuids(entries), uuids(readEntriesFromDisk()));
        }
    }

    @Test
    public void testDeleteFailedSave() throws Exception {
        VaultRepository vault = _vaultManager.getVault();
        List<VaultEntry> oldEntries = new ArrayList<>(vault.getEntries());
        VaultEntry target = oldEntries.get(1);

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            // Open the entry for editing
            AtomicInteger position = new AtomicInteger();
            scenario.onActivity(activity -> {
                RecyclerView view = activity.findViewById(R.id.rvKeyProfiles);
                position.set(((EntryAdapter) view.getAdapter()).getEntryPosition(target));
            });
            onView(withId(R.id.rvKeyProfiles)).perform(RecyclerViewActions.actionOnItemAtPosition(position.get(), longClick()));
            onView(withId(R.id.action_edit)).perform(click());

            // Make saving the vault fail, see testOverwriteFailedSave
            File blocker = new File(getApp().getFilesDir(), VaultRepository.FILENAME + ".new");
            assertTrue(blocker.mkdir());
            try {
                deleteEntry();
            } finally {
                assertTrue(blocker.delete());
            }

            // Since saving failed, we should still be on the edit screen and the entry
            // should still be in the vault, both in memory and on disk
            onView(withId(R.id.action_save)).check(matches(isDisplayed()));
            List<VaultEntry> entries = new ArrayList<>(vault.getEntries());
            assertEquals(oldEntries.size(), entries.size());
            for (int i = 0; i < oldEntries.size(); i++) {
                assertSame(oldEntries.get(i), entries.get(i));
            }
            assertEquals(uuids(oldEntries), uuids(readEntriesFromDisk()));

            // Trying again should delete the entry
            deleteEntry();
            List<UUID> expected = uuids(oldEntries);
            expected.remove(target.getUUID());
            assertEquals(expected, uuids(new ArrayList<>(vault.getEntries())));
            assertEquals(expected, uuids(readEntriesFromDisk()));
            assertEquals(expected, uuids(getShownEntries(scenario)));
        }
    }

    private void deleteEntry() {
        openActionBarOverflowOrOptionsMenu(InstrumentationRegistry.getInstrumentation().getTargetContext());
        onView(withText(R.string.action_delete)).perform(click());
        onView(withId(android.R.id.button1)).perform(click());
    }

    private void enterNewEntry(VaultEntry target, byte[] secret) {
        fillNewEntry(target, secret);
        onView(withId(R.id.action_save)).perform(click());
    }

    private void fillNewEntry(VaultEntry target, byte[] secret) {
        onView(withId(R.id.fab)).perform(click());
        onView(withId(R.id.fab_menu_item_enter)).perform(click());
        onView(withId(R.id.text_name)).perform(typeText(target.getName()), closeSoftKeyboard());
        onView(withId(R.id.text_issuer)).perform(typeText(target.getIssuer()), closeSoftKeyboard());
        onView(withId(R.id.text_secret)).perform(typeText(Base32.encode(secret)), closeSoftKeyboard());
    }

    private void confirmOverwrite(VaultEntry target, int duplicateCount) {
        // The duplicate sheet should be shown, choose to overwrite
        onView(withId(R.id.overwrite_entry)).perform(click());

        // The confirmation dialog should spell out what is lost
        String message = InstrumentationRegistry.getInstrumentation().getTargetContext().getResources().getQuantityString(
                R.plurals.dialog_duplicate_entry_overwrite_dialog_message,
                duplicateCount,
                duplicateCount,
                target.getIssuer(),
                target.getName());
        assertTrue(message, message.contains("permanently lost"));
        onView(withText(message)).inRoot(RootMatchers.isDialog()).check(matches(isDisplayed()));
        onView(withId(android.R.id.button1)).perform(click());
    }

    private void assertOverwritten(ActivityScenario<MainActivity> scenario, List<VaultEntry> oldEntries, VaultEntry target, byte[] secret) throws Exception {
        List<VaultEntry> duplicates = oldEntries.stream()
                .filter(e -> e.hasSameNameAndIssuer(target))
                .collect(Collectors.toList());
        int position = oldEntries.indexOf(duplicates.get(0));

        // The new entry should have taken over the position of the first duplicate
        List<VaultEntry> newEntries = new ArrayList<>(_vaultManager.getVault().getEntries());
        assertEquals(oldEntries.size() - duplicates.size() + 1, newEntries.size());
        VaultEntry newEntry = newEntries.get(position);
        assertTrue(newEntry.hasSameNameAndIssuer(target));
        assertArrayEquals(secret, newEntry.getInfo().getSecret());
        assertFalse(oldEntries.stream().anyMatch(e -> e.getUUID().equals(newEntry.getUUID())));

        // All other entries should still be there, in their original order
        List<UUID> expected = oldEntries.stream()
                .filter(e -> !duplicates.contains(e))
                .map(VaultEntry::getUUID)
                .collect(Collectors.toList());
        expected.add(position, newEntry.getUUID());
        assertEquals(expected, uuids(newEntries));

        // The same should be true for the vault file on disk
        assertEquals(expected, uuids(readEntriesFromDisk()));

        // And for the entry list as shown to the user
        assertEquals(expected, uuids(getShownEntries(scenario)));
    }

    private static List<VaultEntry> getShownEntries(ActivityScenario<MainActivity> scenario) {
        AtomicReference<List<VaultEntry>> shownEntries = new AtomicReference<>();
        scenario.onActivity(activity -> {
            RecyclerView view = activity.findViewById(R.id.rvKeyProfiles);
            EntryAdapter adapter = (EntryAdapter) view.getAdapter();
            int offset = adapter.isErrorCardShown() ? 1 : 0;
            List<VaultEntry> entries = new ArrayList<>();
            for (int i = 0; i < adapter.getShownEntriesCount(); i++) {
                entries.add(adapter.getEntryAtPosition(i + offset));
            }
            shownEntries.set(entries);
        });
        return shownEntries.get();
    }

    private List<VaultEntry> readEntriesFromDisk() throws Exception {
        Vault vault = Vault.fromJson(VaultRepository.readVaultFile(getApp()).getContent());
        return new ArrayList<>(vault.getEntries().getValues());
    }

    private static List<UUID> uuids(List<VaultEntry> entries) {
        return entries.stream().map(VaultEntry::getUUID).collect(Collectors.toList());
    }
}
