package com.fireframe.home;

import android.content.Intent;

/** Signature-protected native destination, available only in the companion integration build. */
final class ImdConnect {
    static final String PACKAGE = "org.imdtv.iptvtv.fireframe";
    private static Intent base() { return new Intent().setClassName(PACKAGE, "org.imdtv.iptvtv.connect.ConnectActivity"); }
    static Intent channel(String name) {
        String id = "IRIB 3".equals(name) ? "IRIB3.ir" : "Varzesh TV".equals(name) ? "VarzeshTV.ir" : null;
        return id == null ? null : base().putExtra("channel_id", id);
    }
    static Intent sports() { return base().putExtra("sports", true); }
}
