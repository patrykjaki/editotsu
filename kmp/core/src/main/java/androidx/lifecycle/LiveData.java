package androidx.lifecycle;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The part of Android's LiveData that the shared code uses. In Java like the original, so Kotlin sees the same `value`. */
public abstract class LiveData<T> {
    private final List<Observer<? super T>> observers = new CopyOnWriteArrayList<>();
    private volatile T value;

    public LiveData() {}

    public LiveData(T value) {
        this.value = value;
    }

    public T getValue() {
        return value;
    }

    protected void setValue(T value) {
        this.value = value;
        for (Observer<? super T> observer : observers) observer.onChanged(value);
    }

    protected void postValue(T value) {
        setValue(value);
    }

    public void observeForever(Observer<? super T> observer) {
        observers.add(observer);
        if (observers.size() == 1) onActive();
        if (value != null) observer.onChanged(value);
    }

    public void removeObserver(Observer<? super T> observer) {
        if (observers.remove(observer) && observers.isEmpty()) onInactive();
    }

    public boolean hasObservers() {
        return !observers.isEmpty();
    }

    protected void onActive() {}

    protected void onInactive() {}
}
