package com.android.internal.telephony;

import android.content.ComponentName;
import android.content.Context;

/** A PC has no app for text messages. */
public final class SmsApplication {
    private SmsApplication() {}
    public static ComponentName getDefaultSmsApplication(Context c, boolean update) { return null; }
}
