package com.beemdevelopment.aegis.otp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class GoogleAuthInfoTest {
    @Test
    public void testGoogleAuthInfoEmptySecret() throws GoogleAuthInfoException {
        String uri = "otpauth://totp/test:test?secret=%s&algo=SHA1&digits=6&period=30";
        GoogleAuthInfo.parseUri(String.format(uri, "AA"));
        assertThrows(GoogleAuthInfoException.class, () -> GoogleAuthInfo.parseUri(String.format(uri, "")));
    }

    @Test
    public void testOtpInfoEmptySecret() throws OtpInfoException {
        OtpInfo info = new TotpInfo(new byte[0]);
        assertThrows(OtpInfoException.class, info::getOtp);
        info = new HotpInfo(new byte[0]);
        assertThrows(OtpInfoException.class, info::getOtp);
        info = new SteamInfo(new byte[0]);
        assertThrows(OtpInfoException.class, info::getOtp);
    }

    @Test
    public void testPinlessMotpUriIsDetected() throws GoogleAuthInfoException {
        // motp:// URIs never carry a PIN, so parseUri leaves it unset and
        // bulk import paths must reject the entry (see #1866).
        GoogleAuthInfo info = GoogleAuthInfo.parseUri("motp://motp/Example:user?secret=0123456789abcdef");
        assertTrue(info.isPinMissing());
    }

    @Test
    public void testIsPinMissing() throws OtpInfoException {
        assertTrue(new GoogleAuthInfo(new MotpInfo(new byte[]{1, 2, 3}), "user", "Example").isPinMissing());
        assertFalse(new GoogleAuthInfo(new MotpInfo(new byte[]{1, 2, 3}, "1234"), "user", "Example").isPinMissing());
        assertTrue(new GoogleAuthInfo(new YandexInfo(new byte[16]), "user", "Example").isPinMissing());
        assertFalse(new GoogleAuthInfo(new YandexInfo(new byte[16], "1234"), "user", "Example").isPinMissing());
        assertFalse(new GoogleAuthInfo(new TotpInfo(new byte[]{1, 2, 3}), "user", "Example").isPinMissing());
    }

    @Test
    public void testPinlessEntryRoundTripsAndFailsGracefully() throws OtpInfoException {
        MotpInfo info = new MotpInfo(new byte[]{1, 2, 3});

        // Serialization must keep the "pin" key even when no PIN is set,
        // otherwise the vault fails to load on the next unlock.
        JSONObject obj = info.toJson();
        assertTrue(obj.has("pin"));

        // Vaults saved by older versions may be missing the key entirely;
        // they must still load, with an empty PIN.
        obj.remove("pin");
        OtpInfo restored = OtpInfo.fromJson(MotpInfo.ID, obj);
        assertEquals("", ((MotpInfo) restored).getPin());

        // Generating a code without a PIN is a checked OtpInfoException
        // (rendered as "ERROR" in the entry list), not a crash.
        assertThrows(OtpInfoException.class, restored::getOtp);
        assertThrows(OtpInfoException.class, info::getOtp);
    }
}
