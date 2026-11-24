package com.fa.baiboly.ui.verses;

/** Marqueur de span portant la définition d'un mot annoté. */
public class AnnotationMarker {

    private final String annotation;

    public AnnotationMarker(String annotation) {
        this.annotation = annotation;
    }

    public String getAnnotation() {
        return annotation;
    }
}