package com.wangzan101.mika.capsule

/** Android calls onAnimationEnd even for a cancelled animator, often inside cancel(). */
internal class SnapCompletion {
    private var pending = true

    fun cancel() { pending = false }

    fun end(place: () -> Unit) {
        if (!pending) return
        pending = false
        place()
    }
}
