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
    @Autowired private BeneficiaryRepository beneficiaries;
    @Autowired private VisitRepository visits;
    @Autowired private ObjectMapper mapper;

    @BeforeEach
    void cleanDb() {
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
