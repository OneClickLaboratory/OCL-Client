package dev.ocl.client.util;

/** Состояние рендера предмета/снаряда, в которое RP tools кладёт свой множитель размера. */
public interface RpToolsScaleState {
    float ocl$rpScale();
    void ocl$rpScale(float scale);
}
