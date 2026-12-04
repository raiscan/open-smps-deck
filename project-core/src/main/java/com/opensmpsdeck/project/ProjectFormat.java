package com.opensmpsdeck.project;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Strict versioned source boundary. Unknown native features are rejected, never discarded. */
public final class ProjectFormat {
    private static final int PRETTY_SOURCE_BYTES = 1_048_576;
    private static final Gson COMPACT_GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private static final Gson GSON = COMPACT_GSON.newBuilder().setPrettyPrinting().create();
    private static final Gson REVIEW_GSON = new GsonBuilder().disableHtmlEscaping().create();
    private ProjectFormat() {}

    public static StudioProject read(String json) {
        if (json == null) throw invalid("project", "JSON text is required");
        int limit = ProjectFiles.maxSourceBytes();
        if (exceedsUtf8Limit(json, limit)) throw invalid("project", ProjectFiles.sourceLimitMessage(limit));
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.setLenient(false);
            JsonElement tree = readValue(reader, 0, false, true);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw invalid("project", "unexpected content after document");
            if(!tree.isJsonObject()) throw invalid("project","must be an object");
            if(!tree.getAsJsonObject().has("formatVersion")) throw invalid("project.formatVersion","required field is missing");
            int version=integer(tree.getAsJsonObject(),"formatVersion");
            if(version<1 || version>6) throw invalid("formatVersion", "only versions 1 through 6 are supported");
            JsonObject root = tree.getAsJsonObject();
            var derivedFrom = root.remove("derivedFrom");
            var detached = root.remove("detachedFromReconstruction");
            if (detached != null && (!detached.isJsonPrimitive() || !detached.getAsJsonPrimitive().isBoolean()))
                throw invalid("detachedFromReconstruction", "must be a boolean");
            var references = optionalList(root.remove("references"), "references", ProjectFormat::reference);
            var notes = optionalList(root.remove("notes"), "notes", ProjectFormat::reviewNote);
            var groups = version == 6 ? list(root, "groupSequences", ProjectFormat::groupSequence) : List.<GroupSequence>of();
            var placements = version == 6 ? list(root, "groupPlacements", ProjectFormat::groupPlacement) : List.<GroupPlacement>of();
            int arrangement = version == 6 ? integer(root, "arrangementVersion") : version;
            if (version == 6) {
                range(arrangement, 1, 4, "arrangementVersion");
                root.remove("groupSequences");
                root.remove("groupPlacements");
                root.remove("arrangementVersion");
            }
            var target = root.remove("target");
            var nativeTempo = root.remove("nativeTempo");
            var loop = root.remove("loop");
            TargetGame game = target == null ? TargetGame.S3K : TargetGame.parse(string(target, "target"));
            JsonObject o = version==5 ? object(tree, "project", "formatVersion", "name", "mode", "ticksPerBeat", "voices", "envelopes", "samples", "nativeProgram")
                    : arrangement==4 ? object(tree, "project", "formatVersion", "name", "mode", "ticksPerBeat", "tempo", "voices", "sequences", "clips", "envelopes", "samples")
                    : arrangement==3 ? object(tree, "project", "formatVersion", "name", "mode", "ticksPerBeat", "tempo", "voices", "sequences", "clips", "envelopes")
                    : object(tree, "project", "formatVersion", "name", "mode", "ticksPerBeat", "tempo", "voices", "sequences", "clips");
            NativeProgram nativeProgram = version==5 ? nativeProgram(o.get("nativeProgram")) : null;
            StudioProject project = new StudioProject(version,string(o,"name"),string(o,"mode"),integer(o,"ticksPerBeat"),nativeProgram==null?integer(o,"tempo"):nativeProgram.tempo(),
                    list(o,"voices",ProjectFormat::voice),
                    version==5?List.of():list(o,"sequences",e->sequence(e,arrangement)),
                    version==5?List.of():list(o,"clips",ProjectFormat::clip),
                    arrangement>=3?list(o,"envelopes",ProjectFormat::envelope):List.of(),
                    arrangement>=4?list(o,"samples",ProjectFormat::sample):List.of(),nativeProgram,references,notes,arrangement,groups,placements,
                    detached != null && detached.getAsBoolean(), retailSongOrigin(derivedFrom), game,
                    nativeTempo == null ? null : integer(nativeTempo, "nativeTempo"), loopPoints(loop));
            validate(project);
            return project;
        } catch (IOException | IllegalStateException e) {
            throw new IllegalArgumentException("Invalid project JSON: " + e.getMessage(), e);
        }
    }

    private static LoopPoints loopPoints(JsonElement element) {
        if (element == null) return null;
        var o = reviewObject(element, "loop", Set.of("entryMutes"), "startTick", "endTick");
        var mutes = optionalList(o.get("entryMutes"), "loop.entryMutes", entry -> {
            JsonObject mute = object(entry, "loop.entryMutes", "lane", "startTick", "endTick");
            try {
                return new LoopPoints.Mute(string(mute, "lane"), integer(mute, "startTick"), integer(mute, "endTick"));
            } catch (IllegalArgumentException failure) {
                throw invalid("loop.entryMutes", failure.getMessage().replaceFirst("^loop\\.entryMutes: ", ""));
            }
        });
        try {
            return new LoopPoints(integer(o, "startTick"), integer(o, "endTick"), mutes);
        } catch (IllegalArgumentException failure) {
            throw invalid("loop", failure.getMessage().replaceFirst("^loop(\\.entryMutes)?: ", ""));
        }
    }

    private static AudioReference reference(JsonElement element) {
        var o = reviewObject(element, "reference", Set.of("role"), "id", "label", "path", "offsetSeconds", "gainDb");
        return new AudioReference(string(o, "id"), string(o, "label"), string(o, "path"),
                decimal(o, "offsetSeconds"), decimal(o, "gainDb"), optionalString(o, "role"));
    }

    private static ReviewNote reviewNote(JsonElement element) {
        var o = reviewObject(element, "review note", Set.of("endSeconds", "laneId", "clipId", "reply"),
                "id", "startSeconds", "text", "author", "status", "createdAt");
        ReviewNote.Reply reply = null;
        if (o.has("reply")) {
            var r = object(o.get("reply"), "reply", "text", "author", "createdAt");
            reply = new ReviewNote.Reply(string(r, "text"), string(r, "author"), string(r, "createdAt"));
        }
        return new ReviewNote(string(o, "id"), decimal(o, "startSeconds"),
                o.has("endSeconds") ? decimal(o, "endSeconds") : null,
                optionalString(o, "laneId"), optionalString(o, "clipId"), string(o, "text"),
                string(o, "author"), string(o, "status"), string(o, "createdAt"), reply);
    }

    /** Standalone JSON array with the same representation used in project files. */
    public static String writeReviewNotes(List<ReviewNote> notes) {
        return GSON.toJson(REVIEW_GSON.toJsonTree(notes)) + "\n";
    }

    private static JsonObject reviewObject(JsonElement value, String at, Set<String> optional, String... required) {
        if (!value.isJsonObject()) throw invalid(at, "must be an object");
        var o = value.getAsJsonObject();
        var keys = Set.of(required);
        for (String key : o.keySet()) {
            if (!keys.contains(key) && !optional.contains(key)) throw invalid(at + "." + key, "unknown field");
        }
        for (String key : required) {
            if (!o.has(key)) throw invalid(at + "." + key, "required field is missing");
        }
        return o;
    }

    private static <T> List<T> optionalList(JsonElement value, String key, Function<JsonElement,T> convert) {
        if (value == null) return List.of();
        if (!value.isJsonArray()) throw invalid(key, "must be an array");
        List<T> result = new ArrayList<>();
        for (JsonElement element : value.getAsJsonArray()) result.add(convert.apply(element));
        return result;
    }

    private static String optionalString(JsonObject o, String key) {
        return o.has(key) ? string(o, key) : null;
    }

    private static double decimal(JsonObject o, String key) {
        var value = o.get(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw invalid(key, "must be a number");
        }
        return value.getAsDouble();
    }

    private static NativeProgram nativeProgram(JsonElement element) {
        JsonObject o = object(element,"nativeProgram","bankBase","headerOffset","localVoiceCount","previewFrames",
                "bankBase64","envelopeSlots","dacSlots");
        return new NativeProgram(integer(o,"bankBase"),integer(o,"headerOffset"),integer(o,"localVoiceCount"),
                integer(o,"previewFrames"),string(o,"bankBase64"),
                list(o,"envelopeSlots",entry -> {
                    JsonObject slot = object(entry,"envelope slot","assetId","slot");
                    return new NativeProgram.EnvelopeSlot(string(slot,"assetId"),integer(slot,"slot"));
                }),
                list(o,"dacSlots",entry -> {
                    JsonObject slot = object(entry,"DAC slot","note","sampleId","rate");
                    return new NativeProgram.DacSlot(integer(slot,"note"),string(slot,"sampleId"),integer(slot,"rate"));
                }));
    }

    public static String write(StudioProject project) {
        validate(project);
        JsonObject o = new JsonObject();
        o.addProperty("formatVersion",project.formatVersion()); o.addProperty("name",project.name()); o.addProperty("mode",project.mode());
        if (project.target() != TargetGame.S3K) o.addProperty("target", project.target().id());
        if (project.nativeTempo() != null) o.addProperty("nativeTempo", project.nativeTempo());
        o.addProperty("ticksPerBeat",project.ticksPerBeat());
        if (project.nativeProgram()==null) o.addProperty("tempo",project.tempo());
        JsonArray voices = new JsonArray();
        for (Voice v : project.voices()) { JsonObject x=new JsonObject(); x.addProperty("id",v.id()); x.addProperty("name",v.name()); if (v.bytes() != null) x.add("bytes", GSON.toJsonTree(v.bytes())); addOrigin(x, v.origin()); voices.add(x); }
        o.add("voices",voices);
        JsonArray sequences = new JsonArray();
        for (Sequence s : project.sequences()) {
            JsonObject x=new JsonObject(); x.addProperty("id",s.id()); x.addProperty("name",s.name()); x.addProperty("type",s.type()); x.addProperty("lengthTicks",s.lengthTicks()); x.addProperty("voiceId",s.voiceId()); x.addProperty("volume",s.volume());
            JsonArray notes = new JsonArray();
            for (NoteEvent n : s.notes()) { JsonObject y=new JsonObject(); y.addProperty("id",n.id()); y.addProperty("tick",n.tick()); y.addProperty("duration",n.duration()); y.addProperty("pitch",n.pitch()); notes.add(y); }
            x.add("notes",notes);
            if(project.arrangementVersion()>=2) {
                JsonArray commands=new JsonArray();
                for(CommandEvent event:s.commands()) {
                    JsonObject y=new JsonObject(); y.addProperty("id",event.id()); y.addProperty("tick",event.tick()); y.addProperty("command",event.command().name());
                    JsonArray arguments=new JsonArray(); event.arguments().forEach(arguments::add); y.add("arguments",arguments);
                    if (event.assetId()!=null) y.addProperty("assetId",event.assetId());
                    commands.add(y);
                }
                x.add("commands",commands); x.addProperty("repeatState",s.repeatState());
            }
            if(project.arrangementVersion()>=3) {
                x.addProperty("psgEnvelopeId",s.psgEnvelopeId());x.addProperty("modulationEnvelopeId",s.modulationEnvelopeId());
            }
            if(project.arrangementVersion()==4) {
                JsonArray triggers=new JsonArray();
                for(SampleTrigger trigger:s.triggers()) {
                    JsonObject y=new JsonObject();y.addProperty("id",trigger.id());y.addProperty("tick",trigger.tick());y.addProperty("sampleId",trigger.sampleId());triggers.add(y);
                }
                x.add("triggers",triggers);
            }
            sequences.add(x);
        }
        if (project.nativeProgram()==null) o.add("sequences",sequences);
        JsonArray clips = new JsonArray();
        for (Clip c : project.clips()) { JsonObject x=new JsonObject(); x.addProperty("id",c.id()); x.addProperty("sequenceId",c.sequenceId()); x.addProperty("lane",c.lane()); x.addProperty("startTick",c.startTick()); x.addProperty("lengthTicks",c.lengthTicks()); clips.add(x); }
        if (project.nativeProgram()==null) o.add("clips",clips);
        if(project.arrangementVersion()>=3) {
            JsonArray envelopes=new JsonArray();
            for(Envelope envelope:project.envelopes()) {
                JsonObject x=new JsonObject();x.addProperty("id",envelope.id());x.addProperty("name",envelope.name());x.addProperty("type",envelope.type());
                if (envelope.bytes() != null) x.add("bytes", GSON.toJsonTree(envelope.bytes()));addOrigin(x, envelope.origin());envelopes.add(x);
            }
            o.add("envelopes",envelopes);
        }
        if(project.arrangementVersion()>=4) {
            JsonArray samples=new JsonArray();
            for(DacSample sample:project.samples()) {
                JsonObject x=new JsonObject();x.addProperty("id",sample.id());x.addProperty("name",sample.name());x.addProperty("rate",sample.rate());if (sample.pcmBase64() != null) x.addProperty("pcmBase64",sample.pcmBase64());addOrigin(x, sample.origin());samples.add(x);
            }
            o.add("samples",samples);
        }
        if (project.detachedFromReconstruction()) o.addProperty("detachedFromReconstruction", true);
        if (project.nativeProgram()!=null) o.add("nativeProgram",GSON.toJsonTree(project.nativeProgram()));
        if (project.formatVersion() == 6) {
            o.addProperty("arrangementVersion", project.arrangementVersion());
            o.add("groupSequences", GSON.toJsonTree(project.groupSequences()));
            o.add("groupPlacements", GSON.toJsonTree(project.groupPlacements()));
        }
        if (!project.references().isEmpty()) o.add("references", REVIEW_GSON.toJsonTree(project.references()));
        if (!project.notes().isEmpty()) o.add("notes", REVIEW_GSON.toJsonTree(project.notes()));
        if (project.derivedFrom() != null) o.add("derivedFrom", REVIEW_GSON.toJsonTree(project.derivedFrom()));
        if (project.loop() != null) {
            JsonObject loop = new JsonObject();
            loop.addProperty("startTick", project.loop().startTick());
            loop.addProperty("endTick", project.loop().endTick());
            if (!project.loop().entryMutes().isEmpty()) {
                JsonArray mutes = new JsonArray();
                for (var mute : project.loop().entryMutes()) {
                    JsonObject x = new JsonObject();
                    x.addProperty("lane", mute.lane()); x.addProperty("startTick", mute.startTick()); x.addProperty("endTick", mute.endTick());
                    mutes.add(x);
                }
                loop.add("entryMutes", mutes);
            }
            o.add("loop", loop);
        }
        String pretty = GSON.toJson(o) + "\n";
        // Keep existing canonical bytes for ordinary projects. Large documents
        // use the same schema and field order with insignificant whitespace removed.
        return exceedsUtf8Limit(pretty, PRETTY_SOURCE_BYTES) ? COMPACT_GSON.toJson(o) + "\n" : pretty;
    }

    private static boolean exceedsUtf8Limit(String source, int limit) {
        // Each UTF-16 code unit accounts for at most three UTF-8 bytes.
        return source.length() > limit || (source.length() > limit / 3
                && source.getBytes(StandardCharsets.UTF_8).length > limit);
    }

    public static void validate(StudioProject project) {
        validatedClips(project, true);
    }

    static List<Clip> validatedClips(StudioProject project) {
        requireResolved(project);
        return validatedClips(project, false);
    }

    public static void requireResolved(StudioProject project) {
        if (project == null) return;
        var missing = new ArrayList<String>();
        for (var voice : project.voices()) if (voice.bytes() == null) missing.add(voice.id());
        for (var envelope : project.envelopes()) if (envelope.bytes() == null) missing.add(envelope.id());
        for (var sample : project.samples()) if (sample.pcmBase64() == null) missing.add(sample.id());
        if (!missing.isEmpty()) throw invalid("project", "needs ROM to resolve stock assets: " + String.join(", ", missing));
    }

    private static void checkRedacted(AssetOrigin origin, String id, boolean allowRedacted) {
        if (!allowRedacted || origin == null || origin.ref() == null)
            throw invalid(id, "missing payload requires a stock reference");
    }

    private static List<Clip> validatedClips(StudioProject project, boolean allowRedacted) {
        if (project == null) throw invalid("project", "document is required");
        if (project.formatVersion()<1 || project.formatVersion()>6) throw invalid("formatVersion", "only versions 1 through 6 are supported");
        if (project.formatVersion() == 6) range(project.arrangementVersion(), 1, 4, "arrangementVersion");
        else if (project.arrangementVersion() != project.formatVersion()
                || !project.groupSequences().isEmpty() || !project.groupPlacements().isEmpty())
            throw invalid("groupSequences", "groups require formatVersion 6");
        validateReview(project);
        text(project.name(),"name");
        if (!"S3K".equals(project.mode())) throw invalid("mode", "only S3K is supported");
        range(project.ticksPerBeat(),1,Integer.MAX_VALUE,"ticksPerBeat"); range(project.tempo(),0,255,"tempo");
        NativeProgram nativeProgram = project.nativeProgram();
        if (project.nativeTempo() != null) {
            if (nativeProgram != null || project.target().s3kRules() || project.tempo() != 0)
                throw invalid("nativeTempo", "requires a classic target arrangement with fallback tempo zero");
            range(project.nativeTempo(), project.target() == TargetGame.S1 ? 2 : 1, 255, "nativeTempo");
        }
        if (project.loop() != null && nativeProgram != null)
            throw invalid("loop", "native projects keep their own control flow");
        if ((project.formatVersion()==5) != (nativeProgram!=null))
            throw invalid("nativeProgram","required only in formatVersion 5");
        if (nativeProgram!=null) {
            if (!project.sequences().isEmpty() || !project.clips().isEmpty())
                throw invalid("nativeProgram","native projects cannot contain sequences or clips");
            if (project.tempo()!=nativeProgram.tempo())
                throw invalid("tempo","must match the native header");
            if (project.voices().size()>128)
                throw invalid("voices","at most 128 global voices can be addressed");
        }
        if (project.voices().size()>256) throw invalid("voices", "at most 256 local voices can be addressed");
        Map<String,Voice> voices = unique(project.voices(), Voice::id, "voices");
        for (Voice v : project.voices()) {
            if (v.origin() != null) v.origin().validateKind("FM_VOICE");
            text(v.name(),"voice '"+v.id()+"'.name");
            if (v.bytes() == null) { checkRedacted(v.origin(), v.id(), allowRedacted); continue; }
            if (v.bytes().size()!=25) throw invalid("voice '"+v.id()+"'.bytes", "exactly 25 native-order bytes are required");
            for (int b : v.bytes()) range(b,0,255,"voice '"+v.id()+"'.bytes");
        }
        if(project.arrangementVersion()<3 && !project.envelopes().isEmpty()) throw invalid("envelopes","envelope assets require formatVersion 3");
        Map<String,Envelope> envelopes=unique(project.envelopes(),Envelope::id,"envelopes");
        int psgCount=0,modulationCount=0;
        for(Envelope envelope:project.envelopes()) {
            if (envelope.origin() != null) envelope.origin().validateKind(envelope.type());
            String at="envelope '"+envelope.id()+"'";text(envelope.name(),at+".name");
            boolean psg = Envelope.PSG_VOLUME.equals(envelope.type());
            if (!psg && !Envelope.MODULATION.equals(envelope.type()))
                throw invalid(at+".type", "must be PSG_VOLUME or MODULATION");
            if (envelope.bytes() == null) {
                checkRedacted(envelope.origin(), envelope.id(), allowRedacted);
            } else if (nativeProgram!=null) {
                range(envelope.bytes().size(),1,256,at+".bytes length");
                for (int value : envelope.bytes()) range(value,0,255,at+".bytes");
            } else {
                try {
                    if (project.arrangementVersion()==4) EnvelopeProgram.validateNativePlayback(envelope.type(),envelope.bytes());
                    else EnvelopeProgram.validate(envelope.type(),envelope.bytes());
                }
                catch(IllegalArgumentException e) { throw invalid(at+".bytes",e.getMessage()); }
            }
            if (psg) psgCount++; else modulationCount++;
        }
        if(psgCount>255) throw invalid("envelopes","at most 255 PSG volume envelopes can be addressed");
        if(modulationCount>127) throw invalid("envelopes","at most 127 modulation envelopes can be addressed; index 128 is reserved for custom modulation");
        if(project.arrangementVersion()<4 && !project.samples().isEmpty()) throw invalid("samples","DAC samples require formatVersion 4");
        DacSample.validateAll(project.samples().stream().filter(sample -> sample.pcmBase64() != null).toList());
        range(project.samples().size(), 0, DacSample.MAX_SAMPLES, "samples");
        for (DacSample sample : project.samples()) {
            text(sample.name(), "sample name");
            DacSample.periodCycles(sample.rate());
            if (sample.origin() != null) sample.origin().validateKind("DAC_SAMPLE");
            if (sample.pcmBase64() == null) checkRedacted(sample.origin(), sample.id(), allowRedacted);
        }
        Map<String,DacSample> samples=unique(project.samples(),DacSample::id,"samples");
        if (nativeProgram!=null) {
            Set<Integer> psgSlots = new HashSet<>();
            Set<Integer> modulationSlots = new HashSet<>();
            for (NativeProgram.EnvelopeSlot slot : nativeProgram.envelopeSlots()) {
                Envelope envelope = envelopes.get(slot.assetId());
                if (envelope==null) throw invalid("envelopeSlots","undefined envelope '"+slot.assetId()+"'");
                boolean psg = Envelope.PSG_VOLUME.equals(envelope.type());
                range(slot.slot(),1,psg?255:127,"envelope slot");
                if (!(psg?psgSlots:modulationSlots).add(slot.slot()))
                    throw invalid("envelopeSlots","duplicate "+envelope.type()+" slot "+slot.slot());
            }
            for (NativeProgram.DacSlot slot : nativeProgram.dacSlots()) {
                if (!samples.containsKey(slot.sampleId()))
                    throw invalid("dacSlots","undefined sample '"+slot.sampleId()+"'");
            }
        }
        Map<String,Sequence> sequences = unique(project.sequences(), Sequence::id, "sequences");
        for (Sequence s : project.sequences()) {
            String at="sequence '"+s.id()+"'"; text(s.name(),at+".name");
            if (!"FM".equals(s.type()) && !"PSG".equals(s.type()) && !"DAC".equals(s.type())) throw invalid(at+".type","use FM, PSG or DAC");
            if(project.arrangementVersion()<4 && ("DAC".equals(s.type()) || !s.triggers().isEmpty())) throw invalid(at,"DAC sources and sample triggers require formatVersion 4");
            range(s.lengthTicks(),1,Integer.MAX_VALUE,at+".lengthTicks"); range(s.volume(),0,127,at+".volume");
            if(!"RESET".equals(s.repeatState()) && !"CARRY".equals(s.repeatState())) throw invalid(at+".repeatState","use RESET or CARRY");
            if(project.arrangementVersion()==1 && (!s.commands().isEmpty() || !"RESET".equals(s.repeatState()))) throw invalid(at,"commands and repeat-state changes require formatVersion 2");
            if(project.arrangementVersion()<3 && (s.psgEnvelopeId()!=null || s.modulationEnvelopeId()!=null)) throw invalid(at,"envelope references require formatVersion 3");
            if(s.type().equals("DAC")) {
                if(s.voiceId()!=null || s.volume()!=127 || !s.notes().isEmpty() || !s.commands().isEmpty()
                        || s.psgEnvelopeId()!=null || s.modulationEnvelopeId()!=null || !"RESET".equals(s.repeatState()))
                    throw invalid(at,"DAC sources require voiceId null, volume 127, empty notes/commands, null envelope references and repeatState RESET");
            } else if(!s.triggers().isEmpty()) throw invalid(at+".triggers","only DAC sources can contain sample triggers");
            unique(s.triggers(),SampleTrigger::id,at+".triggers");
            Set<Integer> triggerTicks=new HashSet<>();
            for(SampleTrigger trigger:s.triggers()) {
                String event=at+" trigger '"+trigger.id()+"'";
                range(trigger.tick(),0,s.lengthTicks()-1,event+".tick");
                if(!triggerTicks.add(trigger.tick())) throw invalid(event+".tick","another sample trigger already uses tick "+trigger.tick());
                if(!samples.containsKey(trigger.sampleId())) throw invalid(event+".sampleId","undefined sample '"+trigger.sampleId()+"'");
            }
            if(s.psgEnvelopeId()!=null) {
                if(!s.type().equals("PSG")) throw invalid(at+".psgEnvelopeId","PSG volume envelopes require a PSG source");
                envelopeReference(envelopes,s.psgEnvelopeId(),Envelope.PSG_VOLUME,at+".psgEnvelopeId");
            }
            if(s.modulationEnvelopeId()!=null) envelopeReference(envelopes,s.modulationEnvelopeId(),Envelope.MODULATION,at+".modulationEnvelopeId");
            if (s.type().equals("FM")) {
                if (!voices.containsKey(s.voiceId())) throw invalid(at+".voiceId","undefined FM voice '"+s.voiceId()+"'");
            } else if (s.voiceId()!=null) throw invalid(at+".voiceId",s.type()+" must use null; PSG uses psgEnvelopeId for a volume envelope");
            unique(s.notes(),NoteEvent::id,at+".notes");
            List<NoteEvent> sorted=s.notes().stream().sorted(Comparator.comparingInt(NoteEvent::tick)).toList();
            long end=0;
            for (NoteEvent n : sorted) {
                String note=at+" note '"+n.id()+"'";
                range(n.tick(),0,Integer.MAX_VALUE,note+".tick"); range(n.duration(),1,Integer.MAX_VALUE,note+".duration");
                // DEF_Z80_T2 has repeated/clamped periods at indices 0..8 and
                // zero periods at 82..83; usable PSG indices 9..81 map to MIDI45..117.
                range(n.pitch(),s.type().equals("PSG")?45:12,s.type().equals("PSG")?117:106,note+".pitch ("+s.type()+")");
                long noteEnd=(long)n.tick()+n.duration();
                if (noteEnd>s.lengthTicks()) throw invalid(note,"must end within sequence length "+s.lengthTicks());
                if (n.tick()<end) throw invalid(note,"overlaps another note; source sequences are monophonic");
                end=noteEnd;
            }
            unique(s.commands(),CommandEvent::id,at+".commands");
            Set<Integer> attacks=new HashSet<>(); s.notes().forEach(n->attacks.add(n.tick()));
            for(CommandEvent event:s.commands()) {
                String command=at+" command '"+event.id()+"'";
                range(event.tick(),0,s.lengthTicks()-1,command+".tick");
                if(event.command()==null) throw invalid(command+".command","a supported native command is required");
                if(project.arrangementVersion()<event.command().minimumVersion()) throw invalid(command,"requires formatVersion "+event.command().minimumVersion());
                if(!event.command().supports(s.type())) throw invalid(command+".command",event.command()+" does not support "+s.type());
                if(event.arguments().size()!=event.command().argumentCount()) throw invalid(command+".arguments","exactly "+event.command().argumentCount()+" raw byte arguments are required");
                for(int argument:event.arguments()) range(argument,0,255,command+".arguments");
                String assetId=event.assetId();
                switch(event.command().asset()) {
                    case NONE -> {
                        if(assetId!=null) throw invalid(command+".assetId","command does not take an asset");
                    }
                    case VOICE -> {
                        if(assetId==null || !voices.containsKey(assetId)) throw invalid(command+".assetId","requires a local FM voice");
                    }
                    case PSG_VOLUME -> {
                        if(assetId!=null) envelopeReference(envelopes,assetId,Envelope.PSG_VOLUME,command+".assetId");
                    }
                    case MODULATION -> {
                        if(assetId!=null) envelopeReference(envelopes,assetId,Envelope.MODULATION,command+".assetId");
                    }
                }
                if(project.arrangementVersion()<4 && event.command()==NativeCommand.MODULATION && !attacks.contains(event.tick())) throw invalid(command,"MODULATION setup currently requires an explicit note attack tick; held setup has native history semantics");
            }
        }
        return new GroupArrangement(project).validate(sequences);
    }

    private static GroupSequence groupSequence(JsonElement e) {
        var o = object(e, "group sequence", "id", "name", "lengthTicks", "clips", "groupPlacements");
        return new GroupSequence(string(o, "id"), string(o, "name"), integer(o, "lengthTicks"),
                list(o, "clips", ProjectFormat::clip), list(o, "groupPlacements", ProjectFormat::groupPlacement));
    }

    private static GroupPlacement groupPlacement(JsonElement e) {
        var o = object(e, "group placement", "id", "groupId", "startTick", "lengthTicks");
        return new GroupPlacement(string(o, "id"), string(o, "groupId"),
                integer(o, "startTick"), integer(o, "lengthTicks"));
    }

    private static Voice voice(JsonElement e) {
        JsonObject o=reviewObject(e,"voice",Set.of("origin","bytes"),"id","name");
        return new Voice(string(o,"id"),string(o,"name"),o.has("bytes") ? list(o,"bytes",x->integer(x,"voice.bytes[]")) : null, origin(o.get("origin")));
    }
    private static Envelope envelope(JsonElement e) {
        JsonObject o=reviewObject(e,"envelope",Set.of("origin","bytes"),"id","name","type");
        return new Envelope(string(o,"id"),string(o,"name"),string(o,"type"),o.has("bytes") ? list(o,"bytes",x->integer(x,"envelope.bytes[]")) : null, origin(o.get("origin")));
    }
    private static DacSample sample(JsonElement e) {
        JsonObject o=reviewObject(e,"sample",Set.of("origin","pcmBase64"),"id","name","rate");
        return new DacSample(string(o,"id"),string(o,"name"),integer(o,"rate"),optionalString(o,"pcmBase64"), origin(o.get("origin")));
    }
    private static void addOrigin(JsonObject asset, AssetOrigin origin) {
        if (origin != null) asset.add("origin", REVIEW_GSON.toJsonTree(origin));
    }

    private static RetailSongOrigin retailSongOrigin(JsonElement value) {
        if (value == null || value.isJsonNull()) return null;
        var o = object(value, "derivedFrom", "type", "game", "songId", "bankSha256");
        return new RetailSongOrigin(string(o, "type"), string(o, "game"),
                integer(o, "songId"), string(o, "bankSha256"));
    }

    private static AssetOrigin origin(JsonElement value) {
        if (value == null) return null;
        var o = reviewObject(value, "origin", Set.of("ref", "transforms", "license", "attribution", "clonedFrom"), "type");
        return new AssetOrigin(string(o, "type"), o.has("ref") ? stockRef(o.get("ref")) : null,
                o.has("transforms") ? list(o, "transforms", ProjectFormat::transform) : null,
                optionalString(o, "license"), optionalString(o, "attribution"), optionalString(o, "clonedFrom"));
    }

    public static StockRef stockRef(JsonElement value) {
        var o = reviewObject(value, "ref", Set.of("songId", "slot", "index", "note"), "game", "table", "sha256");
        return new StockRef(string(o, "game"), string(o, "table"), optionalInteger(o, "songId"),
                optionalInteger(o, "slot"), optionalInteger(o, "index"), optionalInteger(o, "note"), string(o, "sha256"));
    }

    public static AssetOrigin.Transform transform(JsonElement value) {
        var o = reviewObject(value, "transform", Set.of("factor", "start", "end", "bytes"), "op");
        return new AssetOrigin.Transform(string(o, "op"), optionalString(o, "factor"), optionalInteger(o, "start"),
                optionalInteger(o, "end"), o.has("bytes") ? list(o, "bytes", entry -> {
                    var patch = object(entry, "patch byte", "offset", "value");
                    return new AssetOrigin.PatchByte(integer(patch, "offset"), integer(patch, "value"));
                }) : null);
    }

    private static Integer optionalInteger(JsonObject o, String key) {
        return o.has(key) ? integer(o, key) : null;
    }

    private static SampleTrigger trigger(JsonElement e) {
        JsonObject o=object(e,"trigger","id","tick","sampleId");
        return new SampleTrigger(string(o,"id"),integer(o,"tick"),string(o,"sampleId"));
    }
    private static void envelopeReference(Map<String,Envelope> envelopes,String id,String type,String at) {
        Envelope envelope=envelopes.get(id);
        if(envelope==null) throw invalid(at,"undefined envelope '"+id+"'");
        if(!type.equals(envelope.type())) throw invalid(at,"requires a "+type+" envelope");
    }
    private static Sequence sequence(JsonElement e,int version) {
        JsonObject o=version==1 ? object(e,"sequence","id","name","type","lengthTicks","voiceId","volume","notes")
                : version==2 ? object(e,"sequence","id","name","type","lengthTicks","voiceId","volume","notes","commands","repeatState")
                : version==3 ? object(e,"sequence","id","name","type","lengthTicks","voiceId","volume","notes","commands","repeatState","psgEnvelopeId","modulationEnvelopeId")
                : object(e,"sequence","id","name","type","lengthTicks","voiceId","volume","notes","commands","repeatState","psgEnvelopeId","modulationEnvelopeId","triggers");
        String voice=o.get("voiceId").isJsonNull()?null:string(o,"voiceId");
        return new Sequence(string(o,"id"),string(o,"name"),string(o,"type"),integer(o,"lengthTicks"),voice,integer(o,"volume"),list(o,"notes",ProjectFormat::note),
                version==1?List.of():list(o,"commands",entry->command(entry,version)),version==1?"RESET":string(o,"repeatState"),
                version>=3?nullableString(o,"psgEnvelopeId"):null,version>=3?nullableString(o,"modulationEnvelopeId"):null,
                version==4?list(o,"triggers",ProjectFormat::trigger):List.of());
    }
    private static CommandEvent command(JsonElement e,int version) {
        boolean hasAsset=version==4 && e.isJsonObject() && e.getAsJsonObject().has("assetId");
        JsonObject o=hasAsset ? object(e,"command","id","tick","command","arguments","assetId")
                : object(e,"command","id","tick","command","arguments");
        String name=string(o,"command"); NativeCommand command;
        try { command=NativeCommand.valueOf(name); } catch(IllegalArgumentException ex) { throw invalid("command.command","unsupported native command '"+name+"'"); }
        return new CommandEvent(string(o,"id"),integer(o,"tick"),command,list(o,"arguments",x->integer(x,"command.arguments[]")),
                hasAsset?nullableString(o,"assetId"):null);
    }
    private static NoteEvent note(JsonElement e) {
        JsonObject o=object(e,"note","id","tick","duration","pitch"); return new NoteEvent(string(o,"id"),integer(o,"tick"),integer(o,"duration"),integer(o,"pitch"));
    }
    private static Clip clip(JsonElement e) {
        JsonObject o=object(e,"clip","id","sequenceId","lane","startTick","lengthTicks"); return new Clip(string(o,"id"),string(o,"sequenceId"),string(o,"lane"),integer(o,"startTick"),integer(o,"lengthTicks"));
    }
    private static void validateReview(StudioProject project) {
        unique(project.references(), AudioReference::id, "references");
        unique(project.notes(), ReviewNote::id, "notes");
        for (var reference : project.references()) {
            text(reference.label(), "reference.label");
            text(reference.path(), "reference.path");
            java.nio.file.Path.of(reference.path());
            if (reference.role() != null) text(reference.role(), "reference.role");
            if (!Double.isFinite(reference.offsetSeconds()) || !Double.isFinite(reference.gainDb())) {
                throw invalid("reference", "offsetSeconds and gainDb must be finite");
            }
        }
        for (var note : project.notes()) {
            text(note.text(), "note.text");
            text(note.author(), "note.author");
            if (note.laneId() != null) text(note.laneId(), "note.laneId");
            if (note.clipId() != null) text(note.clipId(), "note.clipId");
            if (!Double.isFinite(note.startSeconds()) || note.startSeconds() < 0
                    || note.endSeconds() != null && (!Double.isFinite(note.endSeconds())
                    || note.endSeconds() < note.startSeconds())) {
                throw invalid("note", "require finite times and 0 <= startSeconds <= endSeconds");
            }
            if (!ReviewNote.OPEN.equals(note.status()) && !ReviewNote.RESOLVED.equals(note.status())) {
                throw invalid("note.status", "must be open or resolved");
            }
            ReviewNote.validateTimestamp(note.createdAt());
            if (note.reply() != null) {
                if (note.isOpen()) throw invalid("note.reply", "requires resolved status");
                text(note.reply().text(), "note.reply.text");
                text(note.reply().author(), "note.reply.author");
                ReviewNote.validateTimestamp(note.reply().createdAt());
            }
        }
    }

    private static JsonObject object(JsonElement value,String at,String... names) {
        if (!value.isJsonObject()) throw invalid(at,"must be an object");
        JsonObject o=value.getAsJsonObject(); Set<String> allowed=Set.of(names);
        for (String key : o.keySet()) if (!allowed.contains(key)) throw invalid(at+"."+key,"unknown field; unsupported data cannot be discarded");
        for (String key : names) if (!o.has(key)) throw invalid(at+"."+key,"required field is missing");
        return o;
    }
    private static String string(JsonObject o,String key) { return string(o.get(key), key); }
    private static String string(JsonElement e,String key) {
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) throw invalid(key,"must be a string");
        return e.getAsString();
    }
    private static String nullableString(JsonObject o,String key) { return o.get(key).isJsonNull()?null:string(o,key); }
    private static int integer(JsonObject o,String key) { return integer(o.get(key),key); }
    private static int integer(JsonElement e,String at) {
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw invalid(at,"must be an integer");
        return e.getAsInt(); // readValue checks the original integer spelling and range
    }
    private static <T> List<T> list(JsonObject o,String key,Function<JsonElement,T> convert) {
        JsonElement value=o.get(key); if (value == null || !value.isJsonArray()) throw invalid(key,"must be an array");
        List<T> result=new ArrayList<>(); for (JsonElement e : value.getAsJsonArray()) result.add(convert.apply(e)); return result;
    }
    private static <T> Map<String,T> unique(List<T> values,Function<T,String> id,String at) {
        Map<String,T> result=new HashMap<>();
        for (T value : values) { String key=id.apply(value); text(key,at+".id"); if (result.putIfAbsent(key,value)!=null) throw invalid(at,"duplicate id '"+key+"'"); }
        return result;
    }
    private static void text(String value,String at) { if (value==null || value.isBlank()) throw invalid(at,"must be a nonblank string"); }
    private static void range(int value,int low,int high,String at) { if (value<low || value>high) throw invalid(at,"must be in "+low+".."+high+" (was "+value+")"); }
    private static IllegalArgumentException invalid(String at,String message) { return new IllegalArgumentException(at+": "+message); }

    /** Strict JSON tree for native formats whose numeric fields are all integers. */
    public static JsonElement parseIntegerJson(String source) {
        try (var reader = new JsonReader(new StringReader(source))) {
            reader.setLenient(false);
            JsonElement tree = readValue(reader, 0, false, false);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw invalid("JSON", "unexpected trailing content");
            return tree;
        } catch (IOException | IllegalStateException error) {
            throw new IllegalArgumentException("Invalid JSON: " + error.getMessage(), error);
        }
    }

    /** Gson's tree parser accepts duplicate names; retain strict checks before making a tree. */
    private static JsonElement readValue(JsonReader r,int depth,boolean reviewNumbers,boolean project) throws IOException {
        if (depth>32) throw invalid(r.getPath(),"JSON nesting is too deep");
        return switch(r.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject o=new JsonObject(); Set<String> seen=new HashSet<>(); r.beginObject();
                while (r.hasNext()) {
                    String name = r.nextName();
                    if (!seen.add(name)) throw invalid(r.getPath(), "duplicate field '" + name + "'");
                    boolean reviewField = project && depth == 0 && (name.equals("references") || name.equals("notes"));
                    o.add(name, readValue(r, depth + 1, reviewNumbers || reviewField, project));
                }
                r.endObject(); yield o;
            }
            case BEGIN_ARRAY -> { JsonArray a=new JsonArray(); r.beginArray(); while(r.hasNext()) a.add(readValue(r,depth+1,reviewNumbers,project)); r.endArray(); yield a; }
            case STRING -> new JsonPrimitive(r.nextString());
            case BOOLEAN -> new JsonPrimitive(r.nextBoolean());
            case NULL -> { r.nextNull(); yield JsonNull.INSTANCE; }
            case NUMBER -> {
                String path=r.getPath(), number=r.nextString();
                if (reviewNumbers) yield new JsonPrimitive(Double.parseDouble(number));
                if (!number.matches("-?(0|[1-9][0-9]*)")) throw invalid(path,"must be an integer without fractional or exponential notation");
                try { yield new JsonPrimitive(Integer.parseInt(number)); } catch(NumberFormatException e) { throw invalid(path,"integer is outside 32-bit range"); }
            }
            default -> throw invalid(r.getPath(),"expected a JSON value");
        };
    }
}
