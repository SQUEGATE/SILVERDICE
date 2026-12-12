package com.poolapp.model;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

public final class HolidayLetterDraft {
    public static final String DEFAULT_TITLE = "Holiday Schedule Pool Maintenance Update";
    public static final String DEFAULT_HOLIDAY = "Christmas";
    public static final String DEFAULT_BODY = "As the {holiday} season approaches, we'd like to inform you that our office will be closed from {closed_from}. During this time, the pool will maintain proper water balance to ensure everything remains in excellent condition.\n\n"
            + "Regular service will resume on {resume_date}.\n\n"
            + "If you have any questions, special requests, or concerns, please feel free to contact us - we're always happy to assist.\n\n"
            + "Thank you for your continued support and understanding.\n\n"
            + "Wishing you and your loved ones a joyful and peaceful {holiday}!\n\n"
            + "Warm regards,\n"
            + "Your Pool Service Company: {company_name}";

    private final String title;
    private final String holiday;
    private final String closedFrom;
    private final String resumeDate;
    private final String companyName;
    private final String body;

    public HolidayLetterDraft(String title, String holiday, String closedFrom, String resumeDate,
                              String companyName, String body) {
        this.title = value(title);
        this.holiday = value(holiday);
        this.closedFrom = value(closedFrom);
        this.resumeDate = value(resumeDate);
        this.companyName = value(companyName);
        this.body = value(body);
    }

    public static HolidayLetterDraft defaults(String companyName) {
        return new HolidayLetterDraft(DEFAULT_TITLE, DEFAULT_HOLIDAY, "", "", companyName, DEFAULT_BODY);
    }

    public static HolidayLetterDraft fromJson(String json, String defaultCompanyName) {
        HolidayLetterDraft defaults = defaults(defaultCompanyName);
        if (json == null || json.isBlank()) return defaults;
        JSONObject object = new JSONObject(json);
        return new HolidayLetterDraft(
                stringValue(object, "title", defaults.title),
                stringValue(object, "holiday", defaults.holiday),
                stringValue(object, "closed_from", defaults.closedFrom),
                stringValue(object, "resume_date", defaults.resumeDate),
                stringValue(object, "company_name", defaults.companyName),
                stringValue(object, "body", defaults.body));
    }

    private static String stringValue(JSONObject object, String key, String fallback) {
        if (!object.has(key)) return fallback;
        Object value = object.get(key);
        if (!(value instanceof String)) throw new IllegalArgumentException("Holiday letter field '" + key + "' must be a string.");
        return (String) value;
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }

    public JSONObject toJson() {
        return new JSONObject(toMap());
    }

    public Map<String, String> toMap() {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("title", title);
        fields.put("holiday", holiday);
        fields.put("closed_from", closedFrom);
        fields.put("resume_date", resumeDate);
        fields.put("company_name", companyName);
        fields.put("body", body);
        return fields;
    }

    public String getTitle() { return title; }
    public String getHoliday() { return holiday; }
    public String getClosedFrom() { return closedFrom; }
    public String getResumeDate() { return resumeDate; }
    public String getCompanyName() { return companyName; }
    public String getBody() { return body; }
}
