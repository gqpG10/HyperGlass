package dev.hyperglass;

import java.lang.ref.WeakReference;
import android.view.View;

final class Backdrop {
    final int[] loc = new int[2];
    private final WeakReference<View> ref;
    Backdrop(View v) {
        ref = new WeakReference<View>(v);
    }
    View view() {
        return ref.get();
    }
}
