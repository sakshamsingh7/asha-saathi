package in.ashasaathi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import in.ashasaathi.domain.Beneficiary;
import in.ashasaathi.domain.Visit;
import in.ashasaathi.dto.Draft;
import in.ashasaathi.dto.DueItem;
import in.ashasaathi.dto.TtsRequest;
import in.ashasaathi.dto.TtsResult;
import in.ashasaathi.repo.BeneficiaryRepository;
import in.ashasaathi.repo.ClaimExportRepository;
import in.ashasaathi.repo.VisitRepository;
import in.ashasaathi.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class AshaSaathiCoreTests {

    @Autowired private VisitService visitService;
    @Autowired private ExtractionService extractionService;
    @Autowired private ScheduleService scheduleService;
    @Autowired private QueryService queryService;
    @Autowired private VoiceParser voiceParser;
    @Autowired private RulesEngine rulesEngine;
    @Autowired private ClaimService claimService;
    @Autowired private BeneficiaryRepository beneficiaries;
    @Autowired private VisitRepository visits;
    @Autowired private ClaimExportRepository claimExports;
    @Autowired private ObjectMapper mapper;

    @BeforeEach
    void cleanDb() {
        claimExports.deleteAll();
        visits.deleteAll();
        beneficiaries.deleteAll();
    }

    @Test
    void databaseStartsCompletelyCleanWithZeroSampleRows() {
        assertEquals(0, beneficiaries.count());
        assertEquals(0, visits.count());
    }

    @Test
    void motherIdHijackFixPreservesNewbornNameWhenMotherAlreadyRegistered() {
        // 1. Register pregnant mother Neha Sharma
        Beneficiary neha = new Beneficiary("Neha Sharma", "PREGNANT", "Rampur");
        neha.lmp = LocalDate.now().minusMonths(9);
        neha = beneficiaries.save(neha);

        // 2. VoiceParser parses statement mentioning Neha & her newborn Vivaan — regex may initially match Neha's ID!
        String utterance = "Neha Sharma ne 3 din pehle hospital mein bete Vivaan ko janm diya, vajan 2.9 kg";
        Draft d = voiceParser.parse(utterance, "hi-IN", beneficiaries.findAllByOrderByIdDesc());
        // Simulate Sarvam-105B JSON response returning Vivaan linked to Neha's motherId
        ObjectNode llmJson = mapper.createObjectNode();
        llmJson.put("beneficiaryName", "Vivaan");
        llmJson.put("beneficiaryType", "NEWBORN");
        llmJson.put("intent", "HBNC");
        llmJson.put("motherId", neha.id);
        llmJson.put("motherName", "Neha Sharma");
        llmJson.put("scheduleDay", 3);
        llmJson.put("weightKg", 2.9);
        llmJson.put("deliveryPlace", "FACILITY");

        extractionService.applyExtractedJson(d, llmJson, true, beneficiaries.findAllByOrderByIdDesc());
        Draft preview = visitService.preview(d);

        assertNull(preview.beneficiaryId, "Vivaan must NOT inherit Neha's beneficiaryId");
        assertEquals("Vivaan", preview.beneficiaryName, "Baby's actual name Vivaan must be preserved, not overwritten by Baby of Neha");
        assertEquals("NEWBORN", preview.beneficiaryType);
        assertEquals(neha.id, preview.motherId);
        assertTrue(preview.isNewBeneficiary);

        // 3. Confirming persists Vivaan separately AND transitions Neha from PREGNANT -> POSTNATAL
        Visit saved = visitService.confirm(preview);
        Beneficiary vivaan = beneficiaries.findById(saved.beneficiaryId).orElseThrow();
        Beneficiary updatedNeha = beneficiaries.findById(neha.id).orElseThrow();

        assertEquals("Vivaan", vivaan.name);
        assertEquals(neha.id, vivaan.motherId);
        assertEquals("Rampur", vivaan.village);
        assertEquals("POSTNATAL", updatedNeha.type, "Mother must transition PREGNANT -> POSTNATAL after delivery");
        assertEquals(2, beneficiaries.count());

        // 4. Stale ANC due reminders must NOT fire for POSTNATAL mother
        List<DueItem> due = scheduleService.dueList(LocalDate.now());
        final Long nehaId = neha.id;
        boolean nehaAncDue = due.stream().anyMatch(it -> nehaId.equals(it.beneficiaryId) && "ANC".equals(it.kind));
        assertFalse(nehaAncDue, "POSTNATAL mother must not receive stale ANC due alerts");
    }

    @Test
    void registeringNewbornForUnregisteredMotherAutoCreatesBothSeparateLinkedRows() {
        Draft d = new Draft();
        d.intent = "HBNC";
        d.beneficiaryName = "Aarav";
        d.beneficiaryType = "NEWBORN";
        d.motherName = "Kavita Devi";
        d.village = "Sitapur";
        d.scheduleDay = 5;
        d.weightKg = 2.8;
        d.motherSeparateNote = "Mother reported mild dizziness";
        d.rawText = "Sitapur ki Kavita Devi ke 5 din ke bete Aarav ki HBNC visit";

        Visit saved = visitService.confirm(d);
        Beneficiary aarav = beneficiaries.findById(saved.beneficiaryId).orElseThrow();
        assertNotNull(aarav.motherId);
        Beneficiary kavita = beneficiaries.findById(aarav.motherId).orElseThrow();
        assertEquals("Kavita Devi", kavita.name);
        assertEquals("POSTNATAL", kavita.type);
        assertEquals("Sitapur", kavita.village);
        assertTrue(kavita.householdNotes.contains("mild dizziness"));
        assertEquals(2, beneficiaries.count());
    }

    @Test
    void repeatVisitForExistingChildReusesRowWithZeroDuplicates() {
        Draft first = new Draft();
        first.intent = "HBNC";
        first.beneficiaryName = "Vivaan";
        first.beneficiaryType = "NEWBORN";
        first.motherName = "Neha Sharma";
        first.scheduleDay = 3;
        first.weightKg = 2.9;
        first.rawText = "Vivaan day 3 HBNC";
        Visit v1 = visitService.confirm(first);

        Draft second = new Draft();
        second.intent = "HBNC";
        second.beneficiaryName = "Vivaan";
        second.beneficiaryType = "NEWBORN";
        second.motherName = "Neha Sharma";
        second.scheduleDay = 7;
        second.weightKg = 3.2;
        second.rawText = "Vivaan day 7 HBNC";
        Visit v2 = visitService.confirm(second);

        assertEquals(v1.beneficiaryId, v2.beneficiaryId);
        assertEquals(2, beneficiaries.count());
        assertEquals(2, visits.findByBeneficiaryIdOrderByVisitDateDescIdDesc(v1.beneficiaryId).size());
    }

    @Test
    void devanagariAndFamilyQueriesWorkAgainstRealDb() {
        Draft mom = new Draft();
        mom.intent = "ANC";
        mom.beneficiaryName = "Neha Sharma";
        mom.beneficiaryType = "PREGNANT";
        mom.village = "Rampur";
        mom.pregnancyMonth = 7;
        mom.bpSys = 124;
        mom.bpDia = 82;
        mom.rawText = "Neha ANC";
        visitService.confirm(mom);

        Draft baby = new Draft();
        baby.intent = "HBNC";
        baby.beneficiaryName = "Vivaan";
        baby.beneficiaryType = "NEWBORN";
        baby.motherName = "Neha Sharma";
        baby.scheduleDay = 3;
        baby.weightKg = 3.0;
        baby.rawText = "Vivaan HBNC";
        visitService.confirm(baby);

        Map<String, Object> q1 = queryService.ask("नेहा का बीपी कितना था?");
        assertTrue(String.valueOf(q1.get("answer")).contains("124/82"));

        Map<String, Object> q2 = queryService.ask("Neha ke bachche kaun hain?");
        assertTrue(String.valueOf(q2.get("answer")).contains("Vivaan"));

        Map<String, Object> q3 = queryService.ask("Vivaan ki maa kaun hai?");
        assertTrue(String.valueOf(q3.get("answer")).contains("Neha Sharma"));

        Map<String, Object> q4 = queryService.ask("Kiske ghar jaana hai?");
        assertFalse(String.valueOf(q4.get("answer")).contains("nahi nikal paaya"));

        Map<String, Object> q5 = queryService.ask("Kitne log register hain?");
        assertTrue(String.valueOf(q5.get("answer")).contains("2 log register"));
    }

    @Test
    void motherAndNewbornSeparationInvariantHolds() {
        Beneficiary mother = beneficiaries.save(new Beneficiary("Pooja Verma", "PREGNANT", "Lucknow"));

        Draft ancDraft = new Draft();
        ancDraft.intent = "ANC";
        ancDraft.beneficiaryId = mother.id;
        ancDraft.beneficiaryName = mother.name;
        ancDraft.symptoms = new ArrayList<>(List.of("severe_headache", "not_feeding", "umbilicus_discharge"));

        visitService.enforceMotherNewbornSeparation(ancDraft);
        assertTrue(ancDraft.symptoms.contains("severe_headache"));
        assertFalse(ancDraft.symptoms.contains("not_feeding"));
        assertFalse(ancDraft.symptoms.contains("umbilicus_discharge"));
    }

    @Test
    void bulbulProTagValidationChunkingAndWavStitchingWork() {
        SarvamVoiceService.TagInspection valid = SarvamVoiceService.inspectTags(
                "<happy>आपकी विज़िट पूरी हुई! [LAUGH]</happy> धन्यवाद [SIGH]");
        assertEquals(List.of("<happy>"), valid.emotionTags);
        assertEquals(List.of("[LAUGH]", "[SIGH]"), valid.soundTags);
        assertTrue(valid.warnings.isEmpty());

        SarvamVoiceService svc = new SarvamVoiceService("dummy-local-validation", "bulbul:v4-pro", "hi-IN", "roopa_hi_companion", 90);
        TtsRequest req = new TtsRequest();
        req.text = "<happy> [LAUGH] </happy>";
        TtsResult res = svc.synthesize(req);
        assertFalse(res.ok);
        assertEquals("TAGS_ONLY", res.errorCode);

        String longText = "<happy>पहला वाक्य पूरा हुआ। " + "यह एक लंबा हिंदी परीक्षण वाक्य है जो सीमा जांचता है। ".repeat(12);
        List<String> chunks = SarvamVoiceService.splitForProLimit(longText, 500);
        assertTrue(chunks.size() >= 2);
        for (String chunk : chunks) {
            assertTrue(chunk.length() <= 500);
            assertTrue(chunk.startsWith("<happy>"));
        }

        byte[] stitched = SarvamVoiceService.stitchWavClips(List.of(makeMinimalWav(16), makeMinimalWav(24)));
        assertEquals(44 + 40, stitched.length);
        int dataSize = ByteBuffer.wrap(stitched, 40, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
        assertEquals(40, dataSize);
    }

    @Test
    void dynamicWeightParsingPreservesMultiDigitAndDecimalWeights() {
        assertEquals(58.0, VoiceParser.extractWeightKg("rampur ki neha sharma ka 7va mahina hai bp 126/82 aur vajan 58 kg"));
        assertEquals(62.5, VoiceParser.extractWeightKg("vajan 62.5 kilo"));
        assertEquals(104.0, VoiceParser.extractWeightKg("weight 104 kgs"));
        assertEquals(2.9, VoiceParser.extractWeightKg("baby weight 2.9 kg"));
        assertEquals(2.8, VoiceParser.extractWeightKg("vajan 2800 gram"));
        assertEquals(58.0, VoiceParser.extractWeightKg("vajan 58"));
        assertNull(VoiceParser.extractWeightKg("bp 126/82 aur koi bukhar nahi"));
    }

    @Test
    void tenIndianLanguagesAndRegionalSpeakerMappingConfigured() {
        assertEquals(11, SarvamTranslateService.SUPPORTED_LANGUAGES.size(),
                "Must expose all 10 Indian languages plus English (India)");
        assertEquals("gokul_ta_narration", SarvamTranslateService.speakerForLanguage("ta-IN", "roopa_hi_companion"));
        assertEquals("kavitha_te_narration", SarvamTranslateService.speakerForLanguage("te-IN", "roopa_hi_companion"));
        assertEquals("mrunal_mr_narration", SarvamTranslateService.speakerForLanguage("mr-IN", "roopa_hi_companion"));
        assertEquals("harpreet_pa_narration", SarvamTranslateService.speakerForLanguage("pa-IN", "roopa_hi_companion"));
    }


    @Test
    void highFeverAndPeronMeSoojanAlwaysFiresRedAlertAndMarksHighRisk() {
        String utterance = "Rampur ki Riya Tiwari ko high fever aur peron me soojan hai";
        Draft d = voiceParser.parse(utterance, "hi-IN", beneficiaries.findAllByOrderByIdDesc());
        d.beneficiaryName = "Riya Tiwari";
        Draft preview = visitService.preview(d);

        assertTrue(preview.symptoms.contains("high_fever"), "Must detect high_fever");
        assertTrue(preview.symptoms.contains("swelling"), "Must detect peron me soojan as swelling");
        assertTrue(preview.flags.stream().anyMatch(f -> "RED".equals(f.severity) && "MATERNAL_FEVER_SWELLING_RED".equals(f.ruleId)),
                "Must fire MATERNAL_FEVER_SWELLING_RED");

        Visit saved = visitService.confirm(preview);
        assertEquals("RED", saved.severity);
        assertTrue(saved.referred);
        Beneficiary riya = beneficiaries.findById(saved.beneficiaryId).orElseThrow();
        assertTrue(riya.highRisk);
    }

    @Test
    void clauseBoundedNegationCancelsFeverWithoutCancellingSwelling() {
        Draft d = voiceParser.parse("Neha ko bukhar nahi hai, lekin peron me soojan hai", "hi-IN", List.of());
        d.beneficiaryName = "Neha";
        d.intent = "ANC";
        Draft preview = visitService.preview(d);

        assertFalse(preview.symptoms.contains("high_fever"), "Negated fever must NOT be added");
        assertTrue(preview.symptoms.contains("swelling"), "Swelling in next clause MUST be detected");
        assertEquals("AMBER", rulesEngine.worstSeverity(preview.flags));
    }

    @Test
    void postVisitScheduleDoesNotShowStaleOverdueAncOrCoveredHbncDay() {
        // 1. Pregnant woman registered at 7th month today -> must NOT show overdue Month-3/Month-5 ANC
        Draft anc = new Draft();
        anc.intent = "ANC";
        anc.beneficiaryName = "Sunita Devi";
        anc.beneficiaryType = "PREGNANT";
        anc.pregnancyMonth = 7;
        anc.bpSys = 118;
        anc.bpDia = 76;
        anc.rawText = "Sunita Devi 7va mahina ANC";
        Visit savedAnc = visitService.confirm(anc);

        List<DueItem> dueAfterAnc = scheduleService.dueList(LocalDate.now());
        final Long sunitaId = savedAnc.beneficiaryId;
        boolean anyStaleAnc = dueAfterAnc.stream().anyMatch(it -> sunitaId.equals(it.beneficiaryId) && "ANC".equals(it.kind));
        assertFalse(anyStaleAnc, "7th-month ANC logged today must not immediately show overdue ANC-1/2/3");

        // 2. Newborn HBNC Day 3 logged today -> must advance cleanly to HBNC Day 7 (NOT Day 3)
        Draft baby = new Draft();
        baby.intent = "HBNC";
        baby.beneficiaryName = "Vivaan";
        baby.beneficiaryType = "NEWBORN";
        baby.motherName = "Riya Tiwari";
        baby.deliveryPlace = "FACILITY";
        baby.scheduleDay = 3;
        baby.weightKg = 2.9;
        baby.rawText = "Riya Tiwari ke 3 din ke bete Vivaan ki HBNC visit";
        Visit savedBaby = visitService.confirm(baby);

        List<DueItem> dueAfterHbnc = scheduleService.dueList(LocalDate.now());
        final Long vivaanId = savedBaby.beneficiaryId;
        DueItem nextHbnc = dueAfterHbnc.stream()
                .filter(it -> vivaanId.equals(it.beneficiaryId) && "HBNC".equals(it.kind))
                .findFirst().orElse(null);
        assertNotNull(nextHbnc, "Next HBNC milestone (Day 7) should be scheduled");
        assertTrue(nextHbnc.task.contains("din 7"), "After Day-3 visit, next due HBNC must be Day 7, got: " + nextHbnc.task);
        assertEquals("UPCOMING", nextHbnc.status);
    }

    @Test
    void uipGovernmentImmunizationAgeCutoffsAreEnforcedStrictly() {
        LocalDate today = LocalDate.now();

        // Day-0 newborn -> Hep B-0 (<=24h), OPV-0 (<=15d), BCG (<=1yr) ALL eligible
        Beneficiary day0 = new Beneficiary("Baby Day0", "NEWBORN", "Rampur");
        day0.birthDate = today;
        day0.deliveryPlace = "HOME";
        day0 = beneficiaries.save(day0);

        // Day-5 newborn -> Hep B-0 window (>24h) expired; only OPV-0 & BCG eligible
        Beneficiary day5 = new Beneficiary("Baby Day5", "NEWBORN", "Rampur");
        day5.birthDate = today.minusDays(5);
        day5.deliveryPlace = "HOME";
        day5 = beneficiaries.save(day5);

        // Day-20 newborn -> Hep B-0 & OPV-0 (>15d) expired; only BCG eligible
        Beneficiary day20 = new Beneficiary("Baby Day20", "NEWBORN", "Rampur");
        day20.birthDate = today.minusDays(20);
        day20.deliveryPlace = "HOME";
        day20 = beneficiaries.save(day20);

        List<DueItem> due = scheduleService.dueList(today);
        final Long id0 = day0.id, id5 = day5.id, id20 = day20.id;

        String t0 = due.stream().filter(i -> id0.equals(i.beneficiaryId) && "IMMUNIZATION".equals(i.kind)).findFirst().orElseThrow().task;
        String t5 = due.stream().filter(i -> id5.equals(i.beneficiaryId) && "IMMUNIZATION".equals(i.kind)).findFirst().orElseThrow().task;
        String t20 = due.stream().filter(i -> id20.equals(i.beneficiaryId) && "IMMUNIZATION".equals(i.kind)).findFirst().orElseThrow().task;

        assertTrue(t0.contains("Hepatitis B-0") && t0.contains("OPV-0") && t0.contains("BCG"), "Day 0 must include all 3 birth doses: " + t0);
        assertFalse(t5.contains("Hepatitis B-0"), "Day 5 must exclude Hepatitis B-0 (>24h UIP cutoff): " + t5);
        assertTrue(t5.contains("OPV-0") && t5.contains("BCG"), "Day 5 must include OPV-0 and BCG: " + t5);
        assertFalse(t20.contains("Hepatitis B-0") || t20.contains("OPV-0"), "Day 20 must exclude Hep B-0 & OPV-0: " + t20);
        assertTrue(t20.contains("BCG"), "Day 20 must still include BCG (<=1yr UIP cutoff): " + t20);

        // Marking birth Teeka done clears birth dose immediately
        visitService.markFollowUpComplete(id0, "IMMUNIZATION", t0);
        List<DueItem> afterDone = scheduleService.dueList(today);
        boolean stillBirthDue = afterDone.stream().anyMatch(i -> id0.equals(i.beneficiaryId) && "IMMUNIZATION".equals(i.kind) && i.task.contains("BCG"));
        assertFalse(stillBirthDue, "Completed birth Teeka must disappear immediately");
    }

    @Test
    void claimSheetAssignsIndicativeNhmRupeesAndVoiceRegisterQueriesWork() {
        Draft anc = new Draft();
        anc.intent = "ANC";
        anc.beneficiaryName = "Meera Devi";
        anc.beneficiaryType = "PREGNANT";
        anc.village = "Rampur";
        anc.pregnancyMonth = 6;
        anc.rawText = "Rampur ki Meera Devi ko high fever aur peron me soojan hai";
        visitService.confirm(anc);

        Map<String, Object> sheet = claimService.monthlySheet(java.time.YearMonth.now());
        int estimated = ((Number) sheet.get("estimatedTotalInr")).intValue();
        assertTrue(estimated >= 300, "Indicative NHM rates for ANC + Registration + Referral must produce non-zero estimated total, got: " + estimated);

        Map<String, Object> qClaim = queryService.ask("Is mahine mera kitna hisaab bana?");
        assertTrue(String.valueOf(qClaim.get("answer")).contains("₹" + estimated));
        assertNotNull(qClaim.get("answerDevanagari"));

        Map<String, Object> qSym = queryService.ask("Meera Devi ke lakshan kya hain?");
        assertTrue(String.valueOf(qSym.get("answer")).toLowerCase().contains("high risk"));
        assertNotNull(qSym.get("answerDevanagari"));
    }


    @Test
    void claimExportResetsPendingSheetAndPreservesExportHistory() {
        Draft anc = new Draft();
        anc.intent = "ANC";
        anc.beneficiaryName = "Kavita Devi";
        anc.beneficiaryType = "PREGNANT";
        anc.village = "Sitapur";
        anc.pregnancyMonth = 7;
        anc.rawText = "Sitapur ki Kavita Devi ko tez bukhar aur peron me soojan hai";
        visitService.confirm(anc);

        java.time.YearMonth ym = java.time.YearMonth.now();
        Map<String, Object> before = claimService.monthlySheet(ym);
        assertEquals(1, ((Number) before.get("visitsRecorded")).intValue());
        int estBefore = ((Number) before.get("estimatedTotalInr")).intValue();
        assertTrue(estBefore > 0);

        Map<String, Object> exported = claimService.exportAndReset(ym);
        assertEquals(Boolean.TRUE, exported.get("ok"));

        @SuppressWarnings("unchecked")
        Map<String, Object> after = (Map<String, Object>) exported.get("sheet");
        assertEquals(0, ((Number) after.get("visitsRecorded")).intValue(), "Pending visits must reset to 0 after export");
        assertEquals(0, ((Number) after.get("estimatedTotalInr")).intValue(), "Pending INR total must reset to 0 after export");
        assertEquals(1, ((Number) after.get("exportedVisitsCount")).intValue(), "Exported count must preserve shared records");
        assertEquals(estBefore, ((Number) after.get("exportedEstimatedTotalInr")).intValue());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> history = (List<Map<String, Object>>) after.get("exports");
        assertEquals(1, history.size());
    }

    @Test
    void temperatureRegexNeverGrabsBpOrWeightDigits() {
        assertNull(VoiceParser.extractTempF("kavita ko tez bukhar hai, bp 152/96"));
        assertNull(VoiceParser.extractTempF("riya ko bukhar aur vajan 58 kg hai"));
        assertEquals(101.4, VoiceParser.extractTempF("kavita ko bukhar 101.4 degree hai"));
        assertEquals(101.3, VoiceParser.extractTempF("temperature 38.5 c hai"));
    }

    @Test
    void falsePositiveSingleWordTrapsAreBlocked() {
        Draft d1 = voiceParser.parse("Bachche ko ORS aur polio drop pila diya, nabhi bilkul saaf hai, saans normal chal rahi hai, thanda paani mat dena", "hi-IN", List.of());
        d1.beneficiaryName = "Vivaan";
        d1.beneficiaryType = "NEWBORN";
        d1.intent = "HBNC";
        Draft preview = visitService.preview(d1);

        assertFalse(preview.symptoms.contains("pallor"), "'pila diya' must not trigger pallor");
        assertFalse(preview.symptoms.contains("umbilicus_discharge"), "'nabhi saaf hai' must not trigger infection");
        assertFalse(preview.symptoms.contains("cold_to_touch"), "'thanda paani' must not trigger hypothermia");
        assertFalse(preview.symptoms.contains("breathlessness"), "'saans normal' must not trigger breathlessness");
    }

    @Test
    void chestPainAbdominalPainHeadacheAndUnmappedUrgencyAreHandledDeterministically() {
        Draft dChest = voiceParser.parse("Rampur ke Suresh ko seene me dard ho raha hai", "hi-IN", List.of());
        dChest.beneficiaryName = "Suresh";
        Draft pChest = visitService.preview(dChest);
        assertTrue(pChest.symptoms.contains("chest_pain"));
        assertEquals("RED", rulesEngine.worstSeverity(pChest.flags));

        Draft dPet = voiceParser.parse("Sitapur ki Rekha ko pet me dard hai", "hi-IN", List.of());
        dPet.beneficiaryName = "Rekha";
        Draft pPet = visitService.preview(dPet);
        assertTrue(pPet.symptoms.contains("upper_abdomen_pain"));
        assertEquals("RED", rulesEngine.worstSeverity(pPet.flags));

        Draft dHead = voiceParser.parse("Rampur ki Pooja ko sir me dard hai", "hi-IN", List.of());
        dHead.beneficiaryName = "Pooja";
        Draft pHead = visitService.preview(dHead);
        assertTrue(pHead.symptoms.contains("severe_headache"));
        assertEquals("AMBER", rulesEngine.worstSeverity(pHead.flags));

        Draft dUrgent = voiceParser.parse("Mohanpur ki Radha ki tabiyat bahut kharab hai aur kamar me tez dard hai", "hi-IN", List.of());
        dUrgent.beneficiaryName = "Radha";
        Draft pUrgent = visitService.preview(dUrgent);
        assertTrue(pUrgent.symptoms.contains("general_urgent_complaint"));
        assertEquals("AMBER", rulesEngine.worstSeverity(pUrgent.flags));
    }


    @Test
    void newBeneficiaryPriyankaIsNeverHijackedToExistingPoojaDeviEvenIfLlmHallucinatesId() {
        Beneficiary pooja = beneficiaries.save(new Beneficiary("पूजा देवी", "ADULT", "सीतापुर"));

        String utterance = "सीतापुर की प्रियंका का नया गर्भ पंजीकरण करना है। महीने का गर्भ है।";
        Draft d = voiceParser.parse(utterance, "hi-IN", beneficiaries.findAllByOrderByIdDesc());

        // Simulate Sarvam-105B hallucinating matchedBeneficiaryId = pooja.id and pregnancyMonth = 1
        ObjectNode llmJson = mapper.createObjectNode();
        llmJson.put("matchedBeneficiaryId", pooja.id);
        llmJson.put("beneficiaryName", "प्रियंका");
        llmJson.put("beneficiaryType", "PREGNANT");
        llmJson.put("intent", "REGISTER");
        llmJson.put("village", "सीतापुर");
        llmJson.put("pregnancyMonth", 1);

        extractionService.applyExtractedJson(d, llmJson, true, beneficiaries.findAllByOrderByIdDesc());
        Draft preview = visitService.preview(d);

        assertNull(preview.beneficiaryId, "Priyanka MUST NOT be hijacked to existing Pooja Devi #" + pooja.id);
        assertEquals("प्रियंका", preview.beneficiaryName);
        assertEquals("PREGNANT", preview.beneficiaryType);
        assertTrue(preview.isNewBeneficiary);
        assertNull(preview.pregnancyMonth, "Must NOT accept hallucinated pregnancyMonth when no number was spoken");

        // Even worse case: LLM hallucinates BOTH matchedBeneficiaryId=pooja.id AND beneficiaryName="पूजा देवी"
        Draft d2 = voiceParser.parse(utterance, "hi-IN", beneficiaries.findAllByOrderByIdDesc());
        ObjectNode badLlmJson = mapper.createObjectNode();
        badLlmJson.put("matchedBeneficiaryId", pooja.id);
        badLlmJson.put("beneficiaryName", "पूजा देवी");
        badLlmJson.put("beneficiaryType", "PREGNANT");
        badLlmJson.put("intent", "REGISTER");
        badLlmJson.put("village", "सीतापुर");
        extractionService.applyExtractedJson(d2, badLlmJson, true, beneficiaries.findAllByOrderByIdDesc());
        Draft preview2 = visitService.preview(d2);

        assertNull(preview2.beneficiaryId, "Must reject hallucinated ID even when LLM also copied DB name");
        assertTrue(preview2.beneficiaryName.toLowerCase().contains("priyank"),
                "Must keep VoiceParser's Priyanka instead of hallucinated Pooja Devi, got: " + preview2.beneficiaryName);
    }

    @Test
    void sharedSurnameDeviNeverHijacksNewWomanToExistingPoojaDevi() {
        Beneficiary pooja = beneficiaries.save(new Beneficiary("Pooja Devi", "PREGNANT", "Sitapur"));

        Draft d = voiceParser.parse("Sitapur ki Anita Devi ka naya garbh panjikaran karna hai, 3 mahine ka garbh hai",
                "hi-IN", beneficiaries.findAllByOrderByIdDesc());
        assertNull(d.beneficiaryId, "Anita Devi must NOT match Pooja Devi on shared surname 'Devi'");
        assertEquals("Anita Devi", d.beneficiaryName);
        assertEquals("Sitapur", d.village);
        assertEquals(3, d.pregnancyMonth);

        // Meanwhile, speaking Pooja Devi herself MUST still match Pooja Devi cleanly
        Draft dPooja = voiceParser.parse("Sitapur ki Pooja Devi ko chakkar aa raha hai",
                "hi-IN", beneficiaries.findAllByOrderByIdDesc());
        assertEquals(pooja.id, dPooja.beneficiaryId);
        assertEquals("Pooja Devi", dPooja.beneficiaryName);
    }

    @Test
    void devanagariVillageBeforeNameExtractsPersonNotVillage() {
        Draft d = voiceParser.parse("सीतापुर की प्रियंका का नया गर्भ पंजीकरण करना है। 3 महीने का गर्भ है।",
                "hi-IN", List.of());
        assertNotNull(d.beneficiaryName);
        assertTrue(d.beneficiaryName.toLowerCase().contains("priyank"),
                "Expected Priyanka, got: " + d.beneficiaryName);
        assertFalse(d.beneficiaryName.toLowerCase().contains("sitapur"),
                "Village Sitapur must NOT be placed in beneficiaryName");
        assertEquals(3, d.pregnancyMonth);
    }

    private static byte[] makeMinimalWav(int pcmLen) {
        byte[] wav = new byte[44 + pcmLen];
        wav[0] = 'R'; wav[1] = 'I'; wav[2] = 'F'; wav[3] = 'F';
        ByteBuffer.wrap(wav, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(36 + pcmLen);
        wav[8] = 'W'; wav[9] = 'A'; wav[10] = 'V'; wav[11] = 'E';
        wav[12] = 'f'; wav[13] = 'm'; wav[14] = 't'; wav[15] = ' ';
        ByteBuffer.wrap(wav, 16, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(16);
        ByteBuffer.wrap(wav, 20, 2).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 1);
        ByteBuffer.wrap(wav, 22, 2).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 1);
        ByteBuffer.wrap(wav, 24, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(22050);
        wav[36] = 'd'; wav[37] = 'a'; wav[38] = 't'; wav[39] = 'a';
        ByteBuffer.wrap(wav, 40, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(pcmLen);
        return wav;
    }
}
