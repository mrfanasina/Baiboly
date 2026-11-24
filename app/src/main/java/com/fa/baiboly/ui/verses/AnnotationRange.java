package com.fa.baiboly.ui.verses;

/** Plage de caractères d'un mot annoté dans un verset. */
public class AnnotationRange {

    public int start;
    public int end;
    public String annotation;

    public AnnotationRange(int start, int end, String annotation) {
        this.start = start;
        this.end = end;
        this.annotation = annotation;
    }
}