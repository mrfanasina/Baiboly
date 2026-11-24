package com.fa.baiboly.models;

/** Lecture d'un jour de perikopa, rattachée à un jour (dayId). */
public class PerikopaReading {

    private int id;
    private int dayId;
    private String verse;

    public PerikopaReading() {}

    public PerikopaReading(int id, int dayId, String verse) {
        this.id = id;
        this.dayId = dayId;
        this.verse = verse;
    }

    public int getId() {
        return id;
    }

    public int getDayId() {
        return dayId;
    }

    public String getVerse() {
        return verse;
    }
}