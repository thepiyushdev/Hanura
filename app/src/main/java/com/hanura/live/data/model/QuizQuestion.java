package com.hanura.live.data.model;

public final class QuizQuestion {

    private final String question;
    private final String[] options;
    private final int correctIndex;

    public QuizQuestion(String question, String[] options, int correctIndex) {
        this.question = question;
        this.options = options;
        this.correctIndex = correctIndex;
    }

    public String getQuestion() { return question; }

    public String[] getOptions() { return options; }

    public int getCorrectIndex() { return correctIndex; }
}
