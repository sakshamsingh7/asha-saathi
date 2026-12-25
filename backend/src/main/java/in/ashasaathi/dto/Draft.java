package in.ashasaathi.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structured preview of a spoken or typed visit before the ASHA worker confirms and persists it.
 */
public class Draft {

    public String rawText;
    public String heard;
    public String language = "hi-IN";

    /** ANC | HBNC | HBYC | REGISTER | TB | FP | NCD | IMMUNIZATION | OTHER | QUERY | UNKNOWN */
    public String intent = "UNKNOWN";
    public Long beneficiaryId;
    public String beneficiaryName;
    /** PREGNANT | NEWBORN | CHILD | ADULT */
    public String beneficiaryType;
    public boolean isNewBeneficiary = true;
    public String matchedBy;

    // Demographic & family-link fields extracted from natural speech
    public String gender;
    public Integer age;
    public String village;
    public String mobile;
    public Long motherId;
    public String motherName;
    /** HOME | FACILITY */
    public String deliveryPlace;

    public LocalDate visitDate = LocalDate.now();
    public Integer pregnancyMonth;
    public Integer scheduleDay;

    public Integer bpSys;
    public Integer bpDia;
    public Double weightKg;
    public Double tempF;
    public Double hb;
    public Double sugar;

    public List<String> symptoms = new ArrayList<>();
    public List<String> actions = new ArrayList<>();
    public List<String> questions = new ArrayList<>();
    public List<String> notes = new ArrayList<>();
    public List<Flag> flags = new ArrayList<>();

    /** Holds a mother's symptom/note mentioned during a newborn visit so it never leaks into the baby's record. */
    public String motherSeparateNote;

    public double confidence;
    public String readBack;
    public String readBackDevanagari;
    public boolean edited;
    public boolean sarvamUsed;

    public Map<String, String> fieldSource = new LinkedHashMap<>();
    public List<String> historicalNotes = new ArrayList<>();

    public boolean hasAnyVital() {
        return bpSys != null || bpDia != null || weightKg != null || tempF != null || hb != null || sugar != null;
    }

    public void mark(String field) {
        fieldSource.put(field, "rules");
    }
}
