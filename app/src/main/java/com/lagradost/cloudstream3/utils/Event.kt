package com.lagradost.cloudstream3.utils

import android.content.Context
import java.util.concurrent.CopyOnWriteArraySet

class Event<T> {
    private val observers = CopyOnWriteArraySet<(T) -> Unit>()

    operator fun plusAssign(observer: (T) -> Unit) {
        observers += observer
    }

    operator fun minusAssign(observer: (T) -> Unit) {
        observers -= observer
    }

    operator fun invoke(value: T) = observers.forEach { it(value) }
}

class UiText(private val value: String) {
    fun asString(context: Context): String = value
}
