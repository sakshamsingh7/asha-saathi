package in.ashasaathi.dto;

/** One fired clinical rule. Severity drives the colour and the words on screen. */
public class Flag {
    public String ruleId;
    /** RED | AMBER | INFO */
    public String severity;
    public String hi;
    public String en;
    public String action;
    public String source;

    public Flag() { }

    public Flag(String ruleId, String severity, String hi, String en, String action, String source) {
        this.ruleId = ruleId;
        this.severity = severity;
        this.hi = hi;
        this.en = en;
        this.action = action;
        this.source = source;
    }
}
