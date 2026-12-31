package com.beemdevelopment.aegis;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.longClick;
import static androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withClassName;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.endsWith;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.widget.ImageView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.PerformException;
import androidx.test.espresso.UiController;
import androidx.test.espresso.ViewAction;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;

import com.beemdevelopment.aegis.icons.IconPack;
import com.beemdevelopment.aegis.icons.IconPackException;
import com.beemdevelopment.aegis.icons.IconPackManager;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.ui.MainActivity;
import com.beemdevelopment.aegis.vault.VaultEntry;

import org.hamcrest.Matcher;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.inject.Inject;

import dagger.hilt.android.testing.HiltAndroidTest;

@RunWith(AndroidJUnit4.class)
@HiltAndroidTest
@LargeTest
public class AssignIconsTest extends AegisTest {
    private static final String ISSUER = "Google";
    private static final long ICON_TIMEOUT_MS = 5000;

    @Inject
    protected IconPackManager _iconPackManager;

    private IconPack _iconPack;

    @Before
    public void before() throws IOException, IconPackException {
        initEmptyPlainVault();
        _iconPack = importIconPack();
    }

    @After
    public void after() throws IconPackException {
        if (_iconPack != null) {
            _iconPackManager.removeIconPack(_iconPack);
        }
    }

    /**
     * Regression test for issue #1657.
     */
    @Test
    public void testAssignedIconIsImmediatelyVisible() throws Exception {
        VaultEntry entry = generateEntry(TotpInfo.class, "Bob", ISSUER);
        _vaultManager.getVault().addEntry(entry);
        _vaultManager.save();

        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            onView(withText(ISSUER)).perform(longClick());
            // The toolbar has an overflow button as well, so look for the one in the action mode bar
            onView(allOf(
                    withContentDescription("More options"),
                    isDescendantOfA(withClassName(endsWith("ActionBarContextView")))
            )).perform(click());
            onView(withText(R.string.assign_icons)).perform(click());

            // The icon matching the issuer is preselected
            onView(withId(R.id.action_save)).perform(click());

            assertTrue(_vaultManager.getVault().getEntryByUUID(entry.getUUID()).hasIcon());
            onView(allOf(withId(R.id.ivTextDrawable), isDisplayed())).perform(waitForBitmapIcon());
        }
    }

    private IconPack importIconPack() throws IOException, IconPackException {
        String packDef = "{\"uuid\":\"5b6bd3e5-8b9f-4c0b-9a53-0d1b6d7c1a11\",\"name\":\"Test\",\"version\":1,"
                + "\"icons\":[{\"filename\":\"icon.png\",\"category\":null,\"issuer\":[\"" + ISSUER + "\"]}]}";
        Bitmap bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.RED);

        File file = File.createTempFile("icon-pack", ".zip", getApp().getCacheDir());
        try {
            try (ZipOutputStream outStream = new ZipOutputStream(new FileOutputStream(file))) {
                outStream.putNextEntry(new ZipEntry("pack.json"));
                outStream.write(packDef.getBytes(StandardCharsets.UTF_8));
                outStream.closeEntry();
                outStream.putNextEntry(new ZipEntry("icon.png"));
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, outStream);
                outStream.closeEntry();
            }

            return _iconPackManager.importPack(file);
        } finally {
            file.delete();
        }
    }

    /**
     * Icons are loaded asynchronously, so wait until the generated text icon is replaced with an actual image.
     */
    private static ViewAction waitForBitmapIcon() {
        return new ViewAction() {
            @Override
            public Matcher<View> getConstraints() {
                return isDisplayed();
            }

            @Override
            public String getDescription() {
                return "Wait for a bitmap icon to be shown.";
            }

            @Override
            public void perform(UiController uiController, View view) {
                long deadline = System.currentTimeMillis() + ICON_TIMEOUT_MS;
                while (!(((ImageView) view).getDrawable() instanceof BitmapDrawable)) {
                    if (System.currentTimeMillis() > deadline) {
                        throw new PerformException.Builder()
                                .withActionDescription(getDescription())
                                .withViewDescription(view.toString())
                                .withCause(new TimeoutException("The assigned icon is not visible in the entry list"))
                                .build();
                    }
                    uiController.loopMainThreadForAtLeast(50);
                }
            }
        };
    }
}
