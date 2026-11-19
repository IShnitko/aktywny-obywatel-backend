package pl.edu.pwr.io.community;

/** Polityka samoorganizacji kategorii – reprezentacja API (WF-34). */
public record PolicyDto(String categoryCode, String level, Long updatedBy) {}
