package com.beemdevelopment.aegis;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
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
import static org.junit.Assert.assertTrue;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.matcher.RootMatchers;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.beemdevelopment.aegis.crypto.CryptoUtils;
import com.beemdevelopment.aegis.encoding.Base32;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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

        // The duplicates should have been removed and the new entry added to the end
        List<VaultEntry> newEntries = new ArrayList<>(_vaultManager.getVault().getEntries());
        assertEquals(oldEntries.size() - duplicates.size() + 1, newEntries.size());
        VaultEntry newEntry = newEntries.get(newEntries.size() - 1);
        assertTrue(newEntry.hasSameNameAndIssuer(target));
        assertArrayEquals(secret, newEntry.getInfo().getSecret());
        assertFalse(oldEntries.stream().anyMatch(e -> e.getUUID().equals(newEntry.getUUID())));

        // All other entries should still be there, in their original order
        List<UUID> expected = oldEntries.stream()
                .filter(e -> !duplicates.contains(e))
                .map(VaultEntry::getUUID)
                .collect(Collectors.toList());
        expected.add(newEntry.getUUID());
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
