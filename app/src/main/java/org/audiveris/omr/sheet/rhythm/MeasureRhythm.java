//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                    M e a s u r e R h y t h m                                   //
//                                                                                                //
//------------------------------------------------------------------------------------------------//
// <editor-fold defaultstate="collapsed" desc="hdr">
//
//  Copyright © Audiveris 2026. All rights reserved.
//
//  This program is free software: you can redistribute it and/or modify it under the terms of the
//  GNU Affero General Public License as published by the Free Software Foundation, either version
//  3 of the License, or (at your option) any later version.
//
//  This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
//  without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
//  See the GNU Affero General Public License for more details.
//
//  You should have received a copy of the GNU Affero General Public License along with this
//  program.  If not, see <http://www.gnu.org/licenses/>.
//------------------------------------------------------------------------------------------------//
// </editor-fold>
package org.audiveris.omr.sheet.rhythm;

import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.math.Rational;
import static org.audiveris.omr.math.Rational.THREE_OVER_TWO;
import static org.audiveris.omr.math.Rational.TWO_OVER_THREE;
import static org.audiveris.omr.math.Rational.ZERO;
import org.audiveris.omr.sheet.DurationFactor;
import org.audiveris.omr.sheet.Part;
import org.audiveris.omr.sheet.ProcessingSwitch;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.rhythm.ChordsMapper.Mapping;
import org.audiveris.omr.sheet.rhythm.Slot.CompoundSlot;
import org.audiveris.omr.sheet.rhythm.Slot.MeasureSlot;
import org.audiveris.omr.sheet.rhythm.SlotsRetriever.Rel;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AbstractBeamInter;
import org.audiveris.omr.sig.inter.AbstractChordInter;
import org.audiveris.omr.sig.inter.BeamGroupInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.inter.RestChordInter;
import org.audiveris.omr.sig.inter.TupletInter;
import org.audiveris.omr.sig.relation.BeamRestRelation;
import org.audiveris.omr.sig.relation.NextInVoiceRelation;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.sig.relation.SeparateVoiceRelation;
import org.audiveris.omr.util.Entities;
import org.audiveris.omr.util.HorizontalSide;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeMap;
import static java.util.stream.Collectors.toList;

/**
 * Class <code>MeasureRhythm</code> handles chords voices and time slots for a measure.
 * <p>
 * Voice and time information can be "propagated" from one chord to other chord(s) in the following
 * slots via two grouping mechanisms: tie and beam, plus the "Next in Voice" manual relation.
 * <p>
 * Note that the beam mechanism is able to handle rests embraced between two beamed chords, such
 * rest chords inherit voice and time information (see example below).
 * <br>
 * <img src="doc-files/EmbracedRest.png" alt="EmbracedRest">
 * <p>
 * The following diagram shows the computing of a given slot.
 * <ul>
 * <li>Here we are at slot #3
 * <li>Previous slots have their time offset assigned
 * <li>Some chords, even located in following slots, have their voice already assigned (via tie or
 * beam)
 * <li><b>Active</b> chords are highlighted in yellow
 * <li><b>Incoming</b> chords are pointed by red arrows
 * </ul>
 * <img src="doc-files/SlotComputing.png" alt="SlotComputing">
 *
 * @author Hervé Bitteur
 */
public class MeasureRhythm
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(MeasureRhythm.class);

    //~ Instance fields ----------------------------------------------------------------------------

    /** The dedicated measure. */
    private final Measure measure;

    /** Voices no longer active. */
    private final Set<Voice> extinctVoices = new LinkedHashSet<>();

    /** Compound slots detected. */
    private final List<CompoundSlot> slots = new ArrayList<>();

    /** Voice distance adapted to measure part. */
    private final VoiceDistance voiceDistance;

    /** Switch for support of implicit tuplet signs. */
    private final boolean implicitTuplets;

    /** Should chords map to the voice ending first after the previous slot?. */
    private final boolean strict;

    /** Companion in charge of chords relationships and narrow slots. */
    private SlotsRetriever narrowSlotsRetriever;

    /** Companion in charge of tuplet generation. */
    private final TupletGenerator tupletGenerator;

    /** Groups of chords to read as implicit tuplets from the start. */
    private final List<List<AbstractChordInter>> forcedGroups;

    /** The tuplet factor of some forced groups, told by a printed number. */
    private final Map<List<AbstractChordInter>, DurationFactor> forcedFactors;

    /** The runs that enter while a chord is held, by their first chord. */
    private final Map<AbstractChordInter, LateEntry> lateEntries;

    /** Whether a leftovers timing gave a chord the time of a chord timed after it. */
    private boolean timedLate;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new <code>MeasureRhythm</code> object.
     *
     * @param measure the measure to process
     */
    public MeasureRhythm (Measure measure)
    {
        this(measure, null);
    }

    /**
     * Creates a new <code>MeasureRhythm</code> object, with specific voice penalties.
     *
     * @param measure the measure to process
     * @param tuning  if not null, the voice penalties to use: {noLink, stemDiffTwo, staffDiff}
     */
    public MeasureRhythm (Measure measure,
                          int[] tuning)
    {
        this(measure, tuning, true);
    }

    /**
     * Creates a new <code>MeasureRhythm</code> object, with specific voice penalties, and
     * possibly no implicit tuplets.
     *
     * @param measure  the measure to process
     * @param tuning   if not null, the voice penalties to use: {noLink, stemDiffTwo, staffDiff}
     * @param implicit false for no implicit tuplets in this measure, whatever the switch
     */
    public MeasureRhythm (Measure measure,
                          int[] tuning,
                          boolean implicit)
    {
        this(
                measure,
                tuning,
                implicit,
                Collections.emptyList(),
                Collections.emptyMap(),
                false,
                Collections.emptyMap());
    }

    /**
     * Creates a new <code>MeasureRhythm</code> object, with specific voice penalties,
     * possibly no implicit tuplets, and groups of chords to read as implicit tuplets.
     *
     * @param measure  the measure to process
     * @param tuning   if not null, the voice penalties to use: {noLink, stemDiffTwo, staffDiff}
     * @param implicit false for no implicit tuplets in this measure, whatever the switch
     * @param forced   the groups of chords to read as implicit tuplets, ignored without
     *                 implicit tuplets
     * @param factors  the factor of the groups with a printed number, by identity
     * @param strict   true to map each chord to the voice ending first after the previous slot
     * @param late     the runs that enter while a chord is held, by their first chord
     */
    public MeasureRhythm (Measure measure,
                          int[] tuning,
                          boolean implicit,
                          List<List<AbstractChordInter>> forced,
                          Map<List<AbstractChordInter>, DurationFactor> factors,
                          boolean strict,
                          Map<AbstractChordInter, LateEntry> late)
    {
        this.measure = measure;
        forcedGroups = forced;
        forcedFactors = factors;
        lateEntries = late;
        this.strict = strict;

        final Part part = measure.getPart();
        final Sheet sheet = measure.getStack().getSystem().getSheet();
        final Scale scale = sheet.getScale();
        voiceDistance = part.isMerged() ? new VoiceDistance.Merged(scale)
                : new VoiceDistance.Separated(scale);

        if (tuning != null) {
            voiceDistance.tune(tuning[0], tuning[1], tuning[2]);
        }
        implicitTuplets = implicit && sheet.getStub().getProcessingSwitches().getValue(
                ProcessingSwitch.implicitTuplets);
        tupletGenerator = implicitTuplets ? new TupletGenerator(measure) : null;
    }

    //~ Methods ------------------------------------------------------------------------------------

    //--------------------//
    // buildCompoundSlots //
    //--------------------//
    /**
     * Build the compound slots from the provided sequences of narrow and wide slots.
     * <p>
     * TODO: this implementation is very simplistic.
     * We could be more efficient especially when narrow and wide slots are identical!
     *
     * @param narrowSlots sequence of narrow slots
     * @param wideSlots   sequence of wide slots
     * @return the sequence of compound slots
     */
    private List<CompoundSlot> buildCompoundSlots (List<MeasureSlot> narrowSlots,
                                                   List<MeasureSlot> wideSlots)
    {
        final List<CompoundSlot> compounds = new ArrayList<>();
        final int narrowCount = narrowSlots.size();

        int slotCount = 0;
        int iStart = 0;

        WideSlots:
        for (MeasureSlot wide : wideSlots) {
            final List<AbstractChordInter> wideChords = wide.getChords();

            for (int i = iStart; i < narrowCount; i++) {
                final MeasureSlot narrow = narrowSlots.get(i);

                if (!intersection(wideChords, narrow.getChords())) {
                    if (i > iStart) {
                        compounds.add(
                                new CompoundSlot(
                                        ++slotCount,
                                        measure,
                                        narrowSlots.subList(iStart, i)));
                        iStart = i;

                        continue WideSlots;
                    }
                }
            }

            // Register last slot
            compounds.add(
                    new CompoundSlot(
                            ++slotCount,
                            measure,
                            narrowSlots.subList(iStart, narrowCount)));
        }

        return compounds;
    }

    //-----------------------//
    // clearInterleavedRests //
    //-----------------------//
    /**
     * Clear all {@link BeamRestRelation} instances for this measure, except the manual
     * instances.
     *
     * @since 5.2.3 (before this release, information was (wrongly) detected on-the-fly and not
     *        recorded in project file)
     */
    private void clearInterleavedRests ()
    {
        for (BeamGroupInter beamGroup : measure.getBeamGroups()) {
            for (Inter member : beamGroup.getMembers()) {
                final AbstractBeamInter beam = (AbstractBeamInter) member;
                for (Relation rel : beam.getSig().getRelations(beam, BeamRestRelation.class)) {
                    if (!rel.isManual()) {
                        beam.getSig().removeEdge(rel);
                    }
                }
            }
        }
    }

    //------------------------//
    // detectInterleavedRests //
    //------------------------//
    /**
     * Detect the rest chords that are interleaved between beam chords, and record
     * this information as a {@link BeamRestRelation} between beam and rest.
     *
     * @since 5.2.3 (before this release, information was (wrongly) detected on-the-fly and not
     *        recorded in project file)
     */
    private void detectInterleavedRests ()
    {
        for (BeamGroupInter beamGroup : measure.getBeamGroups()) {
            beamGroup.detectInterleavedRests();
        }
    }

    //-----------//
    // dumpSlots //
    //-----------//
    /**
     * Dump a list of slots.
     *
     * @param title title to be printed
     * @param slots the slot list to dump
     */
    private void dumpSlots (String title,
                            List<? extends MeasureSlot> slots)
    {
        final StringBuilder sb = new StringBuilder(measure.toString());
        sb.append(' ').append(title);

        for (MeasureSlot slot : slots) {
            sb.append("\n   ").append(slot);
        }

        logger.info("{}", sb);
    }

    //------------//
    // finalCheck //
    //------------//
    /**
     * Run a final check on the measure.
     *
     * @return true if ok
     */
    private boolean finalCheck ()
    {
        boolean ok = true;

        // Check if every measure chord has a voice and a time offset
        for (AbstractChordInter ch : measure.getStandardChords()) {
            ok &= (ch.getVoice() != null);
            ok &= (ch.getTimeOffset() != null);
        }

        // A chord mapped after a chord still without time made the measure abnormal, but the
        // leftover chords may all have got their time since, some only from a chord timed after
        // them
        if (ok && timedLate) {
            measure.setAbnormal(false);
        }

        // Check measure duration for every voice
        if (measure.getStack().getExpectedDuration() != null) {
            measure.checkDuration();
            ok &= !measure.isAbnormal();
        }

        return ok;
    }

    //--------------------//
    // getImplicitTuplets //
    //--------------------//
    /**
     * Report the collection of implicit tuplets in this measure.
     *
     * @return all the implicit tuplets in measure
     */
    private List<TupletInter> getImplicitTuplets ()
    {
        return measure.getTuplets().stream().filter(t -> t.isImplicit()).collect(toList());
    }

    //-----------------------//
    // getVoicesWithImplicit //
    //-----------------------//
    /**
     * Report the collection of voices that contain at least one implicit tuplet.
     *
     * @return the voices with an implicit tuplet
     */
    private Set<Voice> getVoicesWithImplicit ()
    {
        Set<Voice> found = null;

        for (Voice voice : measure.getVoices()) {
            for (AbstractChordInter chord : voice.getChords()) {
                final TupletInter tuplet = chord.getTuplet();

                if ((tuplet != null) && tuplet.isImplicit()) {
                    if (found == null) {
                        found = new LinkedHashSet<>();
                    }

                    found.add(voice);

                    break;
                }
            }
        }

        if (found == null) {
            return Collections.emptySet();
        }

        return found;
    }

    //------------------//
    // inspectVoicesEnd //
    //------------------//
    /**
     * Inspect the last portion of voices which have been assigned an implicit tuplet.
     * <p>
     * This is needed to process the chords that follow the last tuplet-involved chord.
     */
    private void inspectVoicesEnd ()
    {
        final Rational expectedDur = measure.getStack().getExpectedDuration();

        for (Voice voice : getVoicesWithImplicit()) {
            final List<AbstractChordInter> chords = voice.getChords();
            final AbstractChordInter lastChordWithTuplet = voice.getLastChordWithTuplet();

            if (lastChordWithTuplet == null) {
                continue;
            }

            final AbstractChordInter first = voice.getChordAfter(lastChordWithTuplet);

            if (first != null) {
                final Rational start = first.getTimeOffset();
                boolean apply = true;

                if (expectedDur != null) {
                    // Check excess ratio
                    final Rational stop = voice.getLastChord().getEndTime();

                    if ((start == null) || (stop == null)) {
                        // A chord left without a time: the portion cannot be measured
                        continue;
                    }

                    final Rational actualDur = stop.minus(start);
                    final Rational normalDur = expectedDur.minus(start);

                    if (normalDur.equals(Rational.ZERO)) {
                        apply = false;
                    } else {
                        final Rational ratio = actualDur.divides(normalDur);

                        if (Rational.THREE_OVER_TWO.equals(ratio)) {
                            logger.debug("{} Last tuplet portion for {}", measure, voice);
                        } else {
                            logger.debug("{} No last tuplet portion for {}", measure, voice);
                            apply = false;
                        }
                    }
                } else {
                    // Assume we can apply tuplet to the last portion
                    logger.debug(
                            "{} no expected duration, last tuplet portion for {}",
                            measure,
                            voice);
                }

                if (apply) {
                    shrinkVoice(null, voice, start);
                }
            }
        }
    }
    //
    //    //------------------//
    //    // inspectVoicesEnd //
    //    //------------------//
    //    /**
    //     * Inspect the last portion without tuplets of voices, for any (implicit) tuplet-based
    //     * adjustment to fit within the measure.
    //     * <p>
    //     * For every voice with an excess compared to the measure end time, we go back from end to
    //     * start, looking for group of chords that a tuplet would shrink enough.
    //     */
    //    private void inspectVoicesEnd ()
    //    {
    //        final Rational expectedDur = measure.getStack().getExpectedDuration();
    //        if (expectedDur == null) {
    //            return;
    //        }
    //
    //        NextVoice:
    //        for (Voice voice : measure.getVoices()) {
    //            // Excess?
    //            final Rational stop = voice.getLastChord().getEndTime();
    //            final Rational excess = stop.minus(expectedDur);
    //
    //            if (excess.compareTo(Rational.ZERO) <= 0) {
    //                continue;
    //            }
    //
    //            final Rational start = expectedDur.minus(excess.times(2));
    //
    //            //  Go back
    //            final List<AbstractChordInter> chords = voice.getChords();
    //            final AbstractChordInter lastChordWithTuplet = voice.getLastChordWithTuplet();
    //
    //            for (int idx = chords.size() - 1; idx >= 0; idx--) {
    //                final AbstractChordInter ch = chords.get(idx);
    //                if (ch == lastChordWithTuplet) {
    //                    continue NextVoice;
    //                }
    //
    //                if (ch.getTimeOffset().equals(start)) {
    //                    shrinkVoice(null, voice, start);
    //                    continue NextVoice;
    //                }
    //            }
    //        }
    //    }

    //--------------//
    // intersection //
    //--------------//
    /**
     * Report whether intersection of the provided collections is not empty.
     *
     * @param one a collection
     * @param two another collection
     * @return true if intersection is not empty
     */
    private boolean intersection (Collection one,
                                  Collection two)
    {
        for (Object obj : one) {
            if (two.contains(obj)) {
                return true;
            }
        }

        return false;
    }

    //--------------//
    // mergeTuplets //
    //--------------//
    /**
     * Check the implicit tuplet signs and replace 3 by 6 where needed.
     */
    private void mergeTuplets ()
    {
        for (Voice voice : getVoicesWithImplicit()) {
            final List<TupletInter> tuplets = voice.getTuplets();

            TupletInter prevTuplet = null;
            List<AbstractChordInter> prevGroup = null;
            BeamGroupInter bgLast = null;

            for (TupletInter tuplet : tuplets) {
                List<AbstractChordInter> group = tuplet.getChords();

                if (bgLast != null) {
                    BeamGroupInter bgFirst = group.get(0).getBeamGroup();

                    if ((bgFirst == bgLast) && (tuplet.getShape() != Shape.TUPLET_OTHER)
                            && (prevTuplet.getShape() != Shape.TUPLET_OTHER)) {
                        logger.debug("Merge {} with {}", prevTuplet, tuplet);
                        removeTuplet(prevTuplet);
                        removeTuplet(tuplet);

                        List<AbstractChordInter> doubleGroup = new ArrayList<>();
                        doubleGroup.addAll(prevGroup);
                        doubleGroup.addAll(group);

                        List<AbstractChordInter> extGroup = new ArrayList<>();
                        tupletGenerator.generateTuplets(doubleGroup, extGroup);
                    }
                }

                prevTuplet = tuplet;
                prevGroup = group;
                bgLast = group.get(group.size() - 1).getBeamGroup();
            }
        }
    }

    //-------------//
    // prevInVoice //
    //-------------//
    /**
     * Report the previous chord with the same voice as the provided chord.
     * <p>
     * We use the relation NextInVoice.
     *
     * @param right the provided chord
     * @return the previous chord in voice, or null
     */
    private AbstractChordInter prevInVoice (AbstractChordInter right)
    {
        final SIGraph sig = right.getSig();

        for (Relation rel : sig.incomingEdgesOf(right)) {
            if (rel instanceof NextInVoiceRelation) {
                return (AbstractChordInter) sig.getOppositeInter(right, rel);
            }
        }

        return null;
    }

    //---------//
    // process //
    //---------//
    /**
     * Process the measure to retrieve voices and time offsets.
     *
     * @return true if OK
     */
    public boolean process ()
    {
        removeTuplets(getImplicitTuplets());

        final List<TupletInter> forcedTuplets = new ArrayList<>();

        if (tupletGenerator != null) {
            for (List<AbstractChordInter> group : forcedGroups) {
                // A pair is a duplet, five are a quintuplet
                final DurationFactor factor = forcedFactors.get(group);
                final TupletInter tuplet = tupletGenerator.generateOneTuplet(
                        group,
                        switch (group.size()) {
                            case 2 -> Shape.TUPLET_TWO;
                            case 5 -> Shape.TUPLET_FIVE;
                            default -> (factor != null) ? Shape.TUPLET_OTHER : null;
                        });

                if ((factor != null) && tuplet.isImplicit()) {
                    tuplet.setDurationFactor(factor);
                }

                forcedTuplets.add(tuplet);
            }
        }

        clearInterleavedRests();
        detectInterleavedRests();

        // Second pass can be used only when implicit tuplets option is enabled
        for (int pass = 1;; pass++) {
            logger.debug("\n{} pass {}", measure, pass);
            measure.resetRhythm();

            // Retrieve narrow slots
            slots.clear();
            narrowSlotsRetriever = new SlotsRetriever(measure, false); // Narrow

            final List<MeasureSlot> narrowSlots = narrowSlotsRetriever.buildSlots();
            if (logger.isTraceEnabled()) {
                dumpSlots("narrowSlots", narrowSlots);
            }

            // Retrieve wide slots
            final SlotsRetriever wideSlotsRetriever = new SlotsRetriever(measure, true); // Wide
            final List<MeasureSlot> wideSlots = wideSlotsRetriever.buildSlots();
            if (logger.isTraceEnabled()) {
                dumpSlots("wideSlots", wideSlots);
            }

            // Merge narrow into wide compounds
            slots.addAll(buildCompoundSlots(narrowSlots, wideSlots));
            if (logger.isTraceEnabled()) {
                dumpSlots("compoundSlots", slots);
            }

            // Starting chords (measure-long rests plus chords of first slot)
            processStartingChords();

            if (slots.isEmpty()) {
                break;
            }

            // Slots list may be shrunk dynamically
            for (int i = 0; i < slots.size(); i++) {
                final CompoundSlot slot = slots.get(i);
                new SlotMapper(slot).mapChords();

                if (slots.contains(slot)) {
                    purgeExtinctVoices(slot);
                } else {
                    i--;
                }
            }

            timeLeftovers();

            if (implicitTuplets) {
                // Inspect last portion of voices
                inspectVoicesEnd();

                // Generate more realistic implicit tuplets
                mergeTuplets();

                if ((pass == 1) && (measure.getStack().getExpectedDuration() != null)) {
                    // Check implicit tuplets on entire measure
                    final List<TupletInter> oldImplicits = getImplicitTuplets();
                    final List<TupletInter> newImplicits = tupletGenerator.findImplicitTuplets();

                    if (!newImplicits.isEmpty()) {
                        // Run pass #2 with the new implicits generated on measure-long voices
                        // (an existing implicit tuplet may have been reused as a new one)
                        oldImplicits.removeAll(newImplicits);
                        oldImplicits.removeAll(forcedTuplets);
                        removeTuplets(oldImplicits);
                        continue;
                    }
                }
            }

            break;
        }

        return finalCheck();
    }

    //-----------------------//
    // processStartingChords //
    //-----------------------//
    /**
     * Process all measure-long rests as well as chords from the first slot.
     * <ul>
     * <li>Assign their voice number, ordered by their vertical position
     * <li>Set their time offset to ZERO
     * </ul>
     */
    private void processStartingChords ()
    {
        final List<AbstractChordInter> rookies = new ArrayList<>();

        final Set<AbstractChordInter> measureRestsChords = measure.getMeasureRestChords();
        rookies.addAll(measureRestsChords);

        if (!slots.isEmpty()) {
            rookies.addAll(slots.get(0).getChords());
        }

        Collections.sort(rookies, Inters.byCenterOrdinate);

        for (AbstractChordInter ch : rookies) {
            // Voice
            measure.addVoice(
                    measureRestsChords.contains(ch) //
                            ? Voice.createMeasureRestVoice((RestChordInter) ch, measure)
                            : new Voice(ch, measure));

            // Time
            ch.setAndPushTime(Rational.ZERO);
        }
    }

    //--------------------//
    // purgeExtinctVoices //
    //--------------------//
    /**
     * Detect which additional voices got extinct before the provided slot.
     * <p>
     * They can't be involved in mapping of the following slots.
     * <p>
     * A voice cannot be flagged as extinct if one of its chords has a NextInVoice
     * relation with a chord located later that the current slot in the same measure.
     *
     * @param slot the provided slot
     */
    private void purgeExtinctVoices (CompoundSlot slot)
    {
        final Rational firstTime = slot.getMembers().get(0).getTimeOffset();

        if (firstTime == null) {
            return;
        }

        VoiceLoop:
        for (Voice voice : measure.getVoices()) {
            if (!voice.isMeasureRest() && !extinctVoices.contains(voice)) {
                final AbstractChordInter lastChord = voice.getLastChord();

                if (lastChord.getTimeOffset() != null) {
                    final Rational end = lastChord.getEndTime();

                    if (end.compareTo(firstTime) < 0) {
                        // Lookup following NextInVoice chord(s) within the current measure
                        AbstractChordInter next = lastChord.getNextChordInVoiceSequence();

                        while ((next != null) && (next.getMeasure() == measure)) {
                            if (slot.compareTo(next.getSlot()) <= 0) {
                                continue VoiceLoop;
                            }

                            next = next.getNextChordInVoiceSequence();
                        }

                        if (lastChord.isVip() || logger.isDebugEnabled()) {
                            logger.info(
                                    "{} {} extinct at {} before slot#{} at {}",
                                    voice,
                                    Inters.ids(voice.getChords()),
                                    end,
                                    slot.getId(),
                                    firstTime);
                        }

                        extinctVoices.add(voice);
                    }
                } else {
                    measure.setAbnormal(true);
                }
            }
        }
    }

    //--------------//
    // removeTuplet //
    //--------------//
    private void removeTuplet (TupletInter tuplet)
    {
        final MeasureStack stack = measure.getStack();
        measure.removeInter(tuplet);
        stack.removeInter(tuplet);
        tuplet.remove();
    }

    //---------------//
    // removeTuplets //
    //---------------//
    /**
     * Remove the provided tuplet signs.
     */
    private void removeTuplets (Collection<TupletInter> tuplets)
    {
        for (TupletInter tuplet : tuplets) {
            removeTuplet(tuplet);
        }
    }

    //---------------//
    // timeLeftovers //
    //---------------//
    /**
     * Give a time to the chords the slot mapping left without one, which the export would
     * drop.
     * <p>
     * A chord alone in its slot gets no time when no voice can take it: the left hand of
     * Interstellar resuming after an unrested gap, under a right-hand half note. Left to
     * right, such a chord follows the chord before it in its voice when that one is timed.
     * Otherwise it takes the time of a timed chord standing in its column, within
     * {@code maxColumnDx}, as the slots failed to group them. Failing that, its time is read
     * from its abscissa, between the nearest timed chords on either side (or the bar line at
     * the measure expected duration), and kept only when it
     * falls close to a whole number of its own duration after the left one, and the chord
     * still ends within the measure.
     */
    private void timeLeftovers ()
    {
        final List<AbstractChordInter> untimed = new ArrayList<>();

        for (AbstractChordInter chord : measure.getStandardChords()) {
            if ((chord.getVoice() != null) && (chord.getTimeOffset() == null)) {
                untimed.add(chord);
            }
        }

        if (untimed.isEmpty()) {
            return;
        }

        Collections.sort(untimed, Inters.byCenterAbscissa);

        final MeasureStack stack = measure.getStack();
        final Rational expected = stack.getExpectedDuration();

        timeWholeVoices(untimed, expected);

        // A chord timed in a sweep may give its time to one met before it in that sweep, as the
        // tied note that continues a triplet group beamed across staves to the first chord of the
        // run on the other staff, in its very column (Debussy's first Arabesque, bar 26).
        // Each chord is timed once: pushing a time through a beam group whose first chord has no
        // time yet takes the time back
        final Set<AbstractChordInter> timed = new HashSet<>();
        boolean progress;
        int sweep = 0;

        do {
            progress = false;
            sweep++;

            for (AbstractChordInter chord : untimed) {
                final Rational dur = chord.getDuration();

                if ((dur == null) || (dur.compareTo(ZERO) <= 0) || (chord.getTimeOffset() != null)
                        || timed.contains(chord)) {
                    continue;
                }

                final AbstractChordInter prev = chord.getVoice().getChordBefore(chord);
                Rational time = null;

                if (prev != null) {
                    if (prev.getTimeOffset() != null) {
                        time = prev.getEndTime();
                    }
                } else {
                    time = timeFromAbscissa(chord, dur, expected);
                }

                if ((time != null) && ((expected == null) || (time.plus(dur).compareTo(expected)
                        <= 0))) {
                    logger.debug("{} {} timed at {}", measure, chord, time);
                    chord.setAndPushTime(time);
                    timed.add(chord);
                    progress = true;

                    if (sweep > 1) {
                        timedLate = true;
                    }
                }
            }
        } while (progress);
    }

    //-----------------//
    // timeWholeVoices //
    //-----------------//
    /**
     * Time a voice none of whose chords got a time, when its durations lead to the end of the
     * measure: from where it then has to start, provided its first chord stands about there.
     * <p>
     * Its first chord may stand in no slot with a time: a rest beside the first chord of the other
     * hand, or a first chord after a misread one. All the chords of the voice would then be lost.
     */
    private void timeWholeVoices (List<AbstractChordInter> untimed,
                                  Rational expected)
    {
        if (expected == null) {
            return;
        }

        final MeasureStack stack = measure.getStack();
        final Set<Voice> voices = new LinkedHashSet<>();

        for (AbstractChordInter chord : untimed) {
            voices.add(chord.getVoice());
        }

        for (Voice voice : voices) {
            final List<AbstractChordInter> chords = voice.getChords();
            Rational total = ZERO;

            for (AbstractChordInter chord : chords) {
                final Rational dur = chord.getDuration();

                if ((chord.getTimeOffset() != null) || (dur == null) || (dur.compareTo(ZERO) <= 0)) {
                    total = null;

                    break;
                }

                total = total.plus(dur);
            }

            if ((total == null) || chords.isEmpty() || (total.compareTo(expected) > 0)) {
                continue;
            }

            final AbstractChordInter first = chords.get(0);
            final Staff staff = first.getTopStaff();
            final double xLeft = stack.getXOffset(
                    measure.getSidePoint(HorizontalSide.LEFT, staff),
                    staff);
            final double xRight = stack.getXOffset(
                    measure.getSidePoint(HorizontalSide.RIGHT, staff),
                    staff);
            final Rational start = expected.minus(total);
            final double place = (stack.getXOffset(first.getCenter()) - xLeft) / (xRight - xLeft);
            final double where = start.doubleValue() / expected.doubleValue();

            // A measure may start with a header, hence more leeway for a voice starting with it
            final Constant.Ratio maxShift = start.equals(ZERO) ? constants.maxFirstVoiceShift
                    : constants.maxWholeVoiceShift;

            if (Math.abs(place - where) <= maxShift.getValue()) {
                logger.debug("{} {} timed at {} from the end", measure, voice, start);
                first.setAndPushTime(start);
            }
        }
    }

    //------------------//
    // timeFromAbscissa //
    //------------------//
    /**
     * The time of a timed chord in the column of the provided chord, else its time read from
     * its abscissa between the nearest timed chords around it, or null if that does not fall
     * close to a whole number of its duration after the left one.
     */
    private Rational timeFromAbscissa (AbstractChordInter chord,
                                       Rational dur,
                                       Rational expected)
    {
        final MeasureStack stack = measure.getStack();
        final double x = stack.getXOffset(chord.getCenter());
        final double maxColumnDx = stack.getSystem().getSheet().getScale().toPixels(
                constants.maxColumnDx);
        AbstractChordInter left = null;
        AbstractChordInter right = null;
        AbstractChordInter column = null;
        double xLeft = 0;
        double xRight = 0;
        double columnDx = 0;

        for (AbstractChordInter other : measure.getStandardChords()) {
            if ((other == chord) || (other.getTimeOffset() == null)) {
                continue;
            }

            final double xo = stack.getXOffset(other.getCenter());
            final double dx = Math.abs(xo - x);

            if ((dx <= maxColumnDx) && ((column == null) || (dx < columnDx))) {
                column = other;
                columnDx = dx;
            }

            if ((xo < x) && ((left == null) || (xo > xLeft))) {
                left = other;
                xLeft = xo;
            } else if ((xo > x) && ((right == null) || (xo < xRight))) {
                right = other;
                xRight = xo;
            }
        }

        if (column != null) {
            return column.getTimeOffset(); // Same column as a timed chord, same time
        }

        if (left == null) {
            return null;
        }

        final Rational tLeft = left.getTimeOffset();
        final Rational tRight;

        if (right != null) {
            tRight = right.getTimeOffset();
        } else if (expected != null) {
            final Staff staff = chord.getTopStaff();
            xRight = stack.getXOffset(
                    measure.getSidePoint(HorizontalSide.RIGHT, staff),
                    staff);
            tRight = expected;
        } else {
            return null;
        }

        if ((tRight.compareTo(tLeft) <= 0) || (xRight <= xLeft)) {
            return null;
        }

        final double span = tRight.minus(tLeft).doubleValue();
        final double steps = (span * (x - xLeft) / (xRight - xLeft)) / dur.doubleValue();
        final long n = Math.round(steps);

        if ((n < 1) || (Math.abs(steps - n) > 0.25)) {
            return null;
        }

        final Rational time = tLeft.plus(dur.times((int) n));

        return (time.compareTo(tRight) < 0) ? time : null;
    }

    //----------//
    // isBinary //
    //----------//
    /**
     * Tell whether a time value owes nothing to a tuplet: its denominator is a power of 2.
     * <p>
     * When the slot time and the end of a voice are both such values, only an implicit
     * triplet can make them meet later on, and only if they are 3 to 2 apart.
     *
     * @param time the time value
     * @return true if binary
     */
    private static boolean isBinary (Rational time)
    {
        final int den = Math.abs(time.den);

        return (den > 0) && ((den & (den - 1)) == 0);
    }

    //----------------//
    // isTripletRatio //
    //----------------//
    /**
     * Tell whether two times from measure start are 3 to 2 apart, as when one voice is made
     * of implicit triplets.
     * <p>
     * A 5 to 4 gap, which an unmarked quintuplet could explain, is not let through: it more
     * often comes from a voice wrongly continued.
     *
     * @param t1 one time
     * @param t2 another time
     * @return true if the larger is 3/2 of the smaller
     */
    private static boolean isTripletRatio (Rational t1,
                                           Rational t2)
    {
        return t1.times(2).equals(t2.times(3)) || t1.times(3).equals(t2.times(2));
    }

    //---------------//
    // sharedRestEnd //
    //---------------//
    /**
     * Report the end of the rest that the voice of the provided chord may share with
     * another voice right after this chord.
     * <p>
     * This is a rest of another voice in the same staff, in a later slot, starting exactly
     * when the chord ends.
     *
     * @param chord the last chord of a voice
     * @return the shared rest end time, or null if no such rest
     */
    private Rational sharedRestEnd (AbstractChordInter chord)
    {
        final Rational end = chord.getEndTime();
        final Voice voice = chord.getVoice();
        final Slot chordSlot = chord.getSlot();

        if ((end == null) || (voice == null) || (chordSlot == null)) {
            return null;
        }

        final Staff staff = chord.getTopStaff();

        for (RestChordInter rest : measure.getRestChords()) {
            final Voice restVoice = rest.getVoice();
            final Slot restSlot = rest.getSlot();

            if ((restVoice != null) && (restVoice != voice) && (rest.getTopStaff() == staff)
                    && (restSlot != null) && (restSlot.compareTo(chordSlot) > 0)
                    && end.equals(rest.getTimeOffset())) {
                return rest.getEndTime();
            }
        }

        return null;
    }

    //-------------//
    // shrinkVoice //
    //-------------//
    /**
     * Shrink times and durations via tuplet for portion of voice since last synchro.
     * <ul>
     * <li>In range [startChord..stopChord[, apply tuplet on chord duration
     * <li>in range ]startChord..stopChord], set time offset on chord (and on related slot)
     *
     * @param stopChord current chord in voice
     * @param lastSync  last good synchro
     */
    private void shrinkVoice (AbstractChordInter stopChord,
                              Voice voice,
                              Rational lastSync)
    {
        if ((voice == null) && (stopChord != null)) {
            voice = stopChord.getVoice();
        }

        if (voice == null) {
            return;
        }

        logger.debug("rectifyVoice stopChord:{} voice:{} lastSync: {}", stopChord, voice, lastSync);

        // Retrieve grouped chords
        final List<AbstractChordInter> chords = voice.getChords();
        int iFirst = 0;

        for (int i = 0; i < chords.size(); i++) {
            final AbstractChordInter chord = chords.get(i);
            final Rational time = chord.getTimeOffset();

            if (time.equals(lastSync)) {
                iFirst = i;

                break;
            }
        }

        final int iBreak = ((stopChord != null) && chords.contains(stopChord)) ? chords.indexOf(
                stopChord) : chords.size();
        final List<AbstractChordInter> group = chords.subList(iFirst, iBreak);

        if (group.isEmpty()) {
            return;
        }

        // Generate implicit tuplets for the group
        final List<AbstractChordInter> extGroup = new ArrayList<>();
        tupletGenerator.generateTuplets(group, extGroup);

        // Modify time offset for chords and slots
        AbstractChordInter prevChord = null;

        for (AbstractChordInter chord : extGroup) {
            if (prevChord != null) {
                final Rational newTime = prevChord.getEndTime();

                if (!newTime.equals(chord.getTimeOffset())) {
                    chord.setAndPushTime(newTime);
                }

                // A chord added by the implicit tuplets may still have no slot
                if (chord.getSlot() instanceof CompoundSlot compound) {
                    compound.getNarrowSlot(chord).setTimeOffset(newTime);
                }
            }

            prevChord = chord;
        }

        if ((prevChord != null) && (stopChord != null)) {
            final Rational newTime = prevChord.getEndTime();

            if (!newTime.equals(stopChord.getTimeOffset())) {
                stopChord.setAndPushTime(newTime);
            }
        }
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // LateEntry //
    //-----------//
    /**
     * A run of chords that enters while a chord of the same staff is held and ends with it,
     * no rest showing the time before the run.
     *
     * @param holder   the held chord
     * @param run      the chords of the run
     * @param delay    the time between the starts of the held chord and of the run, or null for a
     *                 run that ends with the held chord
     * @param previous a chord whose voice goes on with the run, or null for a new voice
     */
    static record LateEntry(AbstractChordInter holder, List<AbstractChordInter> run, Rational delay,
                            AbstractChordInter previous)
    {
        LateEntry (AbstractChordInter holder,
                   List<AbstractChordInter> run)
        {
            this(holder, run, null, null);
        }

        /**
         * Report when the run starts.
         *
         * @return the start time, or null if not known or not after the start of held chord
         */
        Rational start ()
        {
            if (delay != null) {
                final Rational held = holder.getTimeOffset();

                return (held != null) ? held.plus(delay) : null;
            }

            Rational time = holder.getEndTime();

            for (AbstractChordInter chord : run) {
                if ((time == null) || (chord.getDuration() == null)) {
                    return null;
                }

                time = time.minus(chord.getDuration());
            }

            return ((time != null) && (time.compareTo(holder.getTimeOffset()) > 0)) ? time : null;
        }
    }

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.Ratio maxFirstVoiceShift = new Constant.Ratio(
                0.4,
                "Maximum shift, as ratio of measure width, of the first chord of a voice starting the measure");

        private final Constant.Ratio maxWholeVoiceShift = new Constant.Ratio(
                0.1,
                "Maximum shift, as ratio of measure width, of the first chord of a voice timed from the end");

        private final Scale.Fraction maxColumnDx = new Scale.Fraction(
                1.0,
                "Maximum horizontal delta for an untimed chord to take the time of a timed one");
    }

    //------------//
    // SlotMapper //
    //------------//
    /**
     * Class in charge of processing one compound slot.
     */
    private class SlotMapper
    {
        // The compound slot to process
        private final CompoundSlot slot;

        // Incomings
        private final List<AbstractChordInter> rookies;

        // Known voice incompabilities
        private final Set<ChordPair> blackList;

        // Explicit next in voice links
        private final Set<ChordPair> nextList;

        // Current mapping
        private Mapping mapping;

        public SlotMapper (CompoundSlot slot)
        {
            this.slot = slot;
            rookies = new ArrayList<>(slot.getChords());

            blackList = buildSet(SeparateVoiceRelation.class);
            nextList = buildSet((NextInVoiceRelation.class));
        }

        //--------------//
        // analyzeTimes //
        //--------------//
        /**
         * Further analysis of different time values in the same slot.
         * <p>
         * We can suspect a need for implicit tuplet signs when two time values differ in the
         * specific 3/2 ratio since last synchro.
         *
         * @param times the map of detected times
         * @return true if OK
         */
        private boolean analyzeTimes (TreeMap<Rational, List<AbstractChordInter>> times)
        {
            final Entry<Rational, List<AbstractChordInter>> bestEntry = times.firstEntry();
            final Rational bestTime = bestEntry.getKey();
            boolean ok = true;

            for (AbstractChordInter best : bestEntry.getValue()) {
                for (Entry<Rational, List<AbstractChordInter>> entry : times.entrySet()) {
                    if (entry.getKey() != bestTime) {
                        for (AbstractChordInter ch : entry.getValue()) {
                            if (implicitTuplets) {
                                final Rational ratio = deltaRatio(
                                        ch,
                                        entry.getKey(),
                                        best,
                                        bestTime);
                                logger.debug("Ratio {} at {}", ratio, best);

                                if (ratio == null) {
                                    continue;
                                } else if (ZERO.equals(ratio)) {
                                    continue;
                                } else if (THREE_OVER_TWO.equals(ratio)) {
                                    final Rational lastSync = lastSynchro(best, ch);
                                    logger.debug("T1 for {} since {}", entry.getValue(), lastSync);

                                    final Voice voice = (mapping != null) //
                                            ? mapping.ref(ch).getVoice()
                                            : ch.getVoice();
                                    if (voice != null) {
                                        shrinkVoice(ch, voice, lastSync);

                                        continue;
                                    }
                                }
                            }

                            // Discard
                            if (mapping != null) {
                                final ChordPair cp = new ChordPair(ch, mapping.ref(ch), null);
                                logger.debug("Blacklisting {}", cp);
                                blackList.add(cp);
                            }

                            ok = false;
                        }
                    }
                }
            }

            return ok;
        }

        //--------------//
        // applyMapping //
        //--------------//
        /**
         * The current mapping has been validated, we can now apply it by setting voice
         * and time for real.
         */
        private void applyMapping ()
        {
            for (ChordPair pair : mapping.pairs) {
                AbstractChordInter ch = pair.rookie;
                AbstractChordInter act = pair.active;
                ch.setVoice(act.getVoice());

                if (act.getTimeOffset() != null) {
                    final Rational slotTime = narrowTimeOf(ch);

                    if ((slotTime != null) && slotTime.equals(sharedRestEnd(act))) {
                        ch.setAndPushTime(slotTime); // Voice goes on after a shared rest
                    } else {
                        ch.setAndPushTime(act.getEndTime());
                    }
                } else {
                    measure.setAbnormal(true);
                }

                rookies.remove(ch);
            }
        }

        //----------//
        // buildSet //
        //----------//
        /**
         * Initialize the set by looking up for explicit relation class instances.
         *
         * @return the populated sameList
         */
        private Set<ChordPair> buildSet (Class<?> classe)
        {
            final Set<ChordPair> set = new LinkedHashSet<>();

            for (AbstractChordInter ch : rookies) {
                final SIGraph sig = ch.getSig();

                for (Relation rel : sig.getRelations(ch, classe)) {
                    AbstractChordInter other = (AbstractChordInter) sig.getOppositeInter(ch, rel);
                    set.add(new ChordPair(ch, other, null));
                }
            }

            return set;
        }

        //---------------//
        // checkSlotTime //
        //---------------//
        /**
         * Make sure every narrow slot has just one time value.
         * <p>
         * If several time values are inferred, pick up the lowest one and reject the mappings
         * that led to other values.
         *
         * @return true if OK, false if some mapping has been rejected.
         */
        private boolean checkSlotTime ()
        {
            boolean ok = true;

            for (MeasureSlot narrow : slot.getMembers()) {
                final Rational slotTime = narrow.getTimeOffset();

                if (slotTime == null) {
                    final TreeMap<Rational, List<AbstractChordInter>> times //
                            = inferSlotTimes(narrow);

                    switch (times.size()) {
                        // No mapping for this narrow slot
                        case 0 -> logger.debug("No times for {}", narrow);

                        // Perfect case
                        case 1 -> narrow.setTimeOffset(times.firstKey());

                        // Several values
                        default -> {
                            logger.debug("Times {}", times);
                            final Rational lifted = liftThroughSharedRests(times);

                            if (lifted != null) {
                                logger.debug("{} lifted to {} by shared rests", narrow, lifted);
                                narrow.setTimeOffset(lifted);

                                break;
                            }

                            // Check delta ratio since previous synchro (w/o slot time)
                            ok &= analyzeTimes(times);

                            // Pick up the lowest time value
                            narrow.setTimeOffset(times.firstEntry().getKey());
                        }
                    }
                }
            }

            return ok;
        }

        //--------------//
        // narrowTimeOf //
        //--------------//
        /**
         * Report the time of the narrow slot that holds the provided chord.
         *
         * @param chord the chord at hand
         * @return the narrow slot time, or null if not known
         */
        private Rational narrowTimeOf (AbstractChordInter chord)
        {
            for (MeasureSlot narrow : slot.getMembers()) {
                if (narrow.getChords().contains(chord)) {
                    return narrow.getTimeOffset();
                }
            }

            return null;
        }

        //------------------------//
        // liftThroughSharedRests //
        //------------------------//
        /**
         * Check whether the chords of a narrow slot can all agree on the latest time value,
         * because each chord inferring an earlier time follows a voice that a rest of another
         * voice in the same staff carries until that latest time.
         * <p>
         * Two voices in a staff often share one rest drawn between them (Debussy Arabesque 2
         * bar 41: the eighth rest of both staves went to one voice only, and the half chords
         * after it came half a beat early).
         *
         * @param times the times inferred in the narrow slot, with their chords
         * @return the latest time if all chords can agree on it, otherwise null
         */
        private Rational liftThroughSharedRests (TreeMap<Rational, List<AbstractChordInter>> times)
        {
            final Rational last = times.lastKey();

            for (Entry<Rational, List<AbstractChordInter>> entry : times.headMap(last).entrySet()) {
                for (AbstractChordInter ch : entry.getValue()) {
                    final AbstractChordInter act = mapping.ref(ch);

                    if ((act == null) || !last.equals(sharedRestEnd(act))) {
                        return null;
                    }
                }
            }

            return last;
        }

        //-----------------//
        // createNewVoices //
        //-----------------//
        /**
         * For each rookie chord that could not be mapped to any existing voice,
         * start a brand new voice.
         */
        private void createNewVoices ()
        {
            for (AbstractChordInter ch : rookies) {
                if (ch.getVoice() == null) {
                    // Assign a brand new voice to this rookie
                    final Voice voice = new Voice(ch, measure);
                    measure.addVoice(voice);

                    Rational timeOffset = ch.getTimeOffset();

                    if (timeOffset == null) {
                        // Which time to use?
                        // Use time from EQUAL chord if any, else use time from closest sibling
                        final List<AbstractChordInter> siblings = getOrderedSiblings(ch);

                        for (AbstractChordInter sibling : siblings) {
                            if (sibling.getTimeOffset() != null) {
                                timeOffset = sibling.getTimeOffset();
                                ch.setAndPushTime(timeOffset);

                                break;
                            }
                        }

                        if (timeOffset == null) {
                            if (siblings.isEmpty()) {
                                // This chord is alone in its time slot
                                // If adjacent with a chord in previous slot, join previous slot
                                if (mergeWithPreviousSlot(ch)) {
                                    return;
                                }
                            }

                            logger.info("{} No timeOffset for {}", measure, ch);
                        }
                    }
                }
            }
        }

        //------------------//
        // shrinkTripletRun //
        //------------------//
        /**
         * Read as a triplet the run of three equal values that makes a voice longer than another
         * one since their last synchro, when the voice goes on with plain values before they meet
         * again, so that the delta ratio is not 3/2.
         * <p>
         * In bar 84 of Debussy's second Arabesque, three sixteenths with no "3" printed take the
         * time of an eighth, before an eighth of their beam group: the voice meets the other hand
         * 5/4 later than the other hand.
         * <p>
         * The run must be the only one: its value is the excess (three values read as two save
         * one), none of its chords has a tuplet yet, and it starts or ends its beam group with no
         * other chord of the same value next to it.
         *
         * @param setChords the chords of the slot already timed
         * @param slotTime  the slot time
         * @param act       the active chord mapped to a rookie of the slot
         * @param actEnd    the end of the active chord
         * @return true if a run was shrunk
         */
        private boolean shrinkTripletRun (List<AbstractChordInter> setChords,
                                          Rational slotTime,
                                          AbstractChordInter act,
                                          Rational actEnd)
        {
            final boolean setLonger = slotTime.compareTo(actEnd) > 0;

            if (setLonger && (setChords.size() != 1)) {
                return false;
            }

            final Rational excess = setLonger ? slotTime.minus(actEnd) : actEnd.minus(slotTime);
            final AbstractChordInter setCh = setChords.isEmpty() ? null : setChords.get(0);

            if (setCh == null) {
                return false;
            }

            final AbstractChordInter ref = setLonger ? mapping.ref(setCh) : null;
            Voice voice = setLonger ? setCh.getVoice() : act.getVoice();

            if ((voice == null) && (ref != null)) {
                voice = ref.getVoice();
            }

            final Rational lastSync = lastSynchro(setCh, act);

            if ((voice == null) || (lastSync == null)) {
                return false;
            }

            // Chords of the longer voice since the synchro, up to the slot
            final List<AbstractChordInter> chords = voice.getChords();
            int limit;

            if (setLonger) {
                limit = chords.indexOf(setCh);

                if ((limit < 0) && (ref != null)) {
                    limit = chords.indexOf(ref) + 1;
                }
            } else {
                limit = chords.indexOf(act) + 1;
            }

            int found = -1;

            for (int i = 0; i + 3 <= limit; i++) {
                if (isTripletRun(chords, i, lastSync, excess)) {
                    if (found != -1) {
                        return false; // Not a single run
                    }

                    found = i;
                }
            }

            if (found == -1) {
                return false;
            }

            final AbstractChordInter stop = (found + 3 < chords.size()) ? chords.get(found + 3)
                    : null;
            final Rational start = chords.get(found).getTimeOffset();
            logger.debug("T4 for {} since {}", chords.subList(found, found + 3), start);
            shrinkVoice(stop, voice, start);

            return true;
        }

        //--------------//
        // isTripletRun //
        //--------------//
        /**
         * Tell whether three chords of a voice, from the provided index, are a run of the
         * provided value with no tuplet, that starts or ends its beam group.
         */
        private boolean isTripletRun (List<AbstractChordInter> chords,
                                      int index,
                                      Rational lastSync,
                                      Rational value)
        {
            final AbstractChordInter first = chords.get(index);
            final Rational start = first.getTimeOffset();
            final BeamGroupInter group = first.getBeamGroup();

            if ((start == null) || (start.compareTo(lastSync) < 0) || (group == null)) {
                return false;
            }

            for (int i = index; i < index + 3; i++) {
                final AbstractChordInter chord = chords.get(i);

                if (chord.hasTuplet() || (chord.getBeamGroup() != group) || !value.equals(chord
                        .getDurationSansTuplet())) {
                    return false;
                }
            }

            // The run starts or ends a longer beam group, within the measure
            final List<AbstractChordInter> members = new ArrayList<>();

            for (AbstractChordInter chord : group.getChords()) {
                if (chord.getMeasure() == measure) {
                    members.add(chord);
                }
            }

            // A group of just the three chords is left to the tuplet generator
            if (members.size() <= 3) {
                return false;
            }

            Collections.sort(members, Inters.byCenterAbscissa);

            final int pos = members.indexOf(first);

            if ((pos < 0) || ((pos != 0) && (pos != members.size() - 3))) {
                return false;
            }

            // With no other chord of the same value next to it in the group
            for (int i : new int[] { pos - 1, pos + 3 }) {
                if ((i >= 0) && (i < members.size()) && value.equals(members.get(i)
                        .getDurationSansTuplet())) {
                    return false;
                }
            }

            return true;
        }

        //------------//
        // deltaRatio //
        //------------//
        /**
         * Report the delta ratio of the provided two time values, larger then smaller.
         *
         * @param ch1     chord related to first time value
         * @param target1 first time value (the larger)
         * @param ch2     chord related to second time value
         * @param target2 second time value (the smaller)
         * @return the time delta ratio since last common slot
         */
        private Rational deltaRatio (AbstractChordInter ch1,
                                     Rational target1,
                                     AbstractChordInter ch2,
                                     Rational target2)
        {
            final Rational lastSynchro = lastSynchro(ch1, ch2);

            if (lastSynchro == null) {
                return null;
            }

            final Rational delta1 = target1.minus(lastSynchro);
            final Rational delta2 = target2.minus(lastSynchro);

            if (delta2.equals(Rational.ZERO)) {
                return Rational.ZERO;
            }

            return delta1.divides(delta2);
        }

        //---------------//
        // dumpRookieMap //
        //---------------//
        /**
         * Debugging tool that displays, for each rookie chord, the active chords it can
         * be mapped with.
         *
         * @param actives the collection of available chords
         */
        public void dumpRookieMap (List<AbstractChordInter> actives)
        {
            final StringBuilder sb = new StringBuilder();
            sb.append("Slot #").append(slot.getId()).append(" rookieMap:");

            for (AbstractChordInter rookie : rookies) {
                sb.append("\n   rookie ").append(rookie).append(":");

                for (AbstractChordInter act : actives) {
                    final StringBuilder details = new StringBuilder();
                    final int dist = voiceDistance.getDistance(act, rookie, details);
                    final String time = (act.getTimeOffset() != null) //
                            ? act.getEndTime().toString()
                            : "NT";
                    final String T = act.hasTuplet() ? "T" : " ";
                    sb.append(
                            String.format(
                                    "%n%8d %4s %1s active %s %s",
                                    dist,
                                    time,
                                    T,
                                    act,
                                    details));
                }
            }

            logger.info("{}", sb);
        }

        //--------------------//
        // getOrderedSiblings //
        //--------------------//
        /**
         * For a provided rookie, report the collection of other chords within the same
         * compound slot, ordered by decreasing relevance for sharing same time value.
         *
         * @param rookie the provided rookie
         * @return the ordered collection of siblings
         */
        private List<AbstractChordInter> getOrderedSiblings (final AbstractChordInter rookie)
        {
            final MeasureStack stack = measure.getStack();
            final double x = stack.getXOffset(rookie.getCenter());
            final List<AbstractChordInter> siblings = new ArrayList<>(slot.getChords());
            siblings.remove(rookie);

            Collections.sort(
                    siblings,
                    (AbstractChordInter c1,
                     AbstractChordInter c2) -> {
                        // In fact any SlotsRetriever (narrow or wide) could fit!
                        final Rel r1 = narrowSlotsRetriever.getRel(rookie, c1);
                        final Rel r2 = narrowSlotsRetriever.getRel(rookie, c2);

                        if (r1 == Rel.EQUAL) {
                            if (r2 == Rel.EQUAL) {
                                return 0;
                            } else {
                                return -1;
                            }
                        } else {
                            if (r2 == Rel.EQUAL) {
                                return +1;
                            } else {
                                double x1 = stack.getXOffset(c1.getCenter());
                                double x2 = stack.getXOffset(c2.getCenter());

                                return Double.compare(Math.abs(x1 - x), Math.abs(x2 - x));
                            }
                        }
                    });

            return siblings;
        }

        //--------------//
        // getSetChords //
        //--------------//
        /**
         * Among the provided chords, report those with time offset already set.
         *
         * @param chords all provided chords
         * @return the chords with time set
         */
        private List<AbstractChordInter> getSetChords (List<AbstractChordInter> chords)
        {
            final List<AbstractChordInter> set = new ArrayList<>();

            for (AbstractChordInter chord : chords) {
                if (chord.getTimeOffset() != null) {
                    set.add(chord);
                }
            }

            return set;
        }

        //----------------//
        // inferSlotTimes //
        //----------------//
        /**
         * Based on the current mapping proposal, infer the possible slot time(s) for
         * the provided narrow slot.
         *
         * @param narrowSlot the narrow slot to inspect
         * @return map of time values inferred
         */
        private TreeMap<Rational, List<AbstractChordInter>> inferSlotTimes (MeasureSlot narrowSlot)
        {
            final TreeMap<Rational, List<AbstractChordInter>> times = new TreeMap<>();

            for (AbstractChordInter chord : narrowSlot.getChords()) {
                final AbstractChordInter act = mapping.ref(chord);

                if (act != null) {
                    if (act.getTimeOffset() != null) {
                        final Rational end = act.getEndTime();
                        List<AbstractChordInter> list = times.get(end);

                        if (list == null) {
                            times.put(end, list = new ArrayList<>());
                        }

                        list.add(chord);
                    } else {
                        measure.setAbnormal(true);
                    }
                }
            }

            return times;
        }

        //-------------//
        // lastSynchro //
        //-------------//
        /**
         * Given two chords (with different time values) in separate voices, look back
         * in these voices for the last common time value, without tuplet.
         *
         * @param ch1 chord in a voice
         * @param ch2 chord in a different voice
         * @return the last time value these two voices have in common
         */
        private Rational lastSynchro (AbstractChordInter ch1,
                                      AbstractChordInter ch2)
        {
            final List<Rational> l1 = timesUntil(ch1);
            final List<Rational> l2 = timesUntil(ch2);

            final List<Rational> commons = new ArrayList<>(l1);
            commons.retainAll(l2);

            if (commons.isEmpty()) {
                if (!l1.isEmpty()) {
                    return l1.get(0);
                }

                return null;
            }

            return commons.get(commons.size() - 1);
        }

        //-----------//
        // mapChords //
        //-----------//
        public boolean mapChords ()
        {
            boolean ok = true;

            // Runs entering while a chord is held
            startLateEntries();

            // Chords grouped with previous chords
            // Check time consistency of grouped chords in the same narrow slot
            for (MeasureSlot narrow : slot.getMembers()) {
                final TreeMap<Rational, List<AbstractChordInter>> times = readSlotTimes(narrow);

                if (times.size() == 1) {
                    // All grouped chords in narrow slot agree, set slot time accordingly
                    final Rational time = times.keySet().iterator().next();
                    narrow.setTimeOffset(time);
                } else if (times.size() > 1) {
                    // Time problem detected in a narrow slot
                    // Some data is wrong (recognition problem or implicit tuplet)
                    logger.info("{} Time inconsistency in {}", measure, times);
                    ok &= analyzeTimes(times);
                }
            }

            // Purge rookies which have voice already defined (via tie or beam group)
            purgeRookiesSet();

            if (rookies.isEmpty()) {
                return ok;
            }

            // Map some rookies to some actives
            mapRookies();

            if (rookies.isEmpty()) {
                return ok;
            }

            // Create a brand new voice for each rookie left
            createNewVoices();

            return ok;
        }

        //------------//
        // mapRookies //
        //------------//
        /**
         * Try to map some rookies to some active voices.
         * <p>
         * Strategy for <b>no-implicit-tuplet-mode</b> is the following:
         * <p>
         * The principle is to assume that all chords in a given narrow slot share the same time.
         * However, we may not know this slot time initially.
         * The slot time is initially known only if it's the slot #1 in measure or if it contains at
         * least one chord grouped (via beam, tie or NextInVoice) to a chord in a previous slot.
         * <p>
         * Otherwise, the slot time has to be determined by the slot chords themselves, using the
         * end time of their previous chords in their mapped voices.
         * If all chords don't agree, we select the smallest time value.
         * <p>
         * For any chord in slot which does not fit with the slot time, we reject its voice mapping
         * and new voice mappings can be tried.
         * <p>
         * If no suitable mapping can be found, the rookie chord is left over.
         * (These chords left over will end up creating new voices).
         */
        private void mapRookies ()
        {
            final Rational measureDuration = measure.getStack().getExpectedDuration();

            // Still active chords
            final List<AbstractChordInter> actives = retrieveActives();

            if (actives.isEmpty()) {
                return; // Since we have nothing to map with!
            }

            if (logger.isDebugEnabled() || Entities.containsVip(rookies)) {
                dumpRookieMap(actives);
            }

            boolean done = false;

            Iteration:
            while (!done) {
                done = true;
                final ChordsMapper mapper = new ChordsMapper(
                        rookies,
                        actives,
                        voiceDistance,
                        blackList,
                        nextList);
                mapping = mapper.process();
                logger.debug("{}", mapping);

                ///mapper.processAll(); // Feature not yet OK

                if (mapping.pairs.isEmpty()) {
                    return;
                }

                // Check mapping before actual commit
                for (MeasureSlot narrow : slot.getMembers()) {
                    final Rational slotTime = narrow.getTimeOffset();

                    if (strict && (slotTime == null)) {
                        final ChordPair late = lateMapping(narrow, actives);

                        if (late != null) {
                            logger.debug("{} strict: discarding {}", slot, late);
                            blackList.add(late);
                            done = false;

                            continue Iteration;
                        }
                    }

                    if (slotTime != null) {
                        final List<AbstractChordInter> narrowChords = narrow.getChords();
                        final List<AbstractChordInter> setChords = getSetChords(narrowChords);

                        for (ChordPair pair : mapping.pairsOf(narrowChords)) {
                            final AbstractChordInter ch = pair.rookie;
                            final AbstractChordInter act = pair.active;
                            final Rational actEnd = act.getEndTime();

                            if (actEnd == null) {
                                return; // Computing cannot continue
                            }

                            if (measureDuration != null) {
                                final Rational chEnd = shrunkEnd(setChords, slotTime, act, actEnd)
                                        .plus(ch.getDuration());
                                if (chEnd.compareTo(measureDuration) > 0) {
                                    logger.debug("Too late ending for {} plus {}", act, ch);
                                    if (!nextList.contains(pair) && !blackList.contains(pair)) {
                                        blackList.add(pair);
                                        done = false;

                                        continue Iteration;
                                    }
                                }
                            }

                            if (!actEnd.equals(slotTime) && !slotTime.equals(sharedRestEnd(act))) {
                                logger.debug("{} slotTime:{} end:{}", slot, slotTime, actEnd);

                                if (implicitTuplets && (!setChords.isEmpty() || !isBinary(slotTime)
                                        || !isBinary(actEnd) || isTripletRatio(slotTime, actEnd))) {
                                    // Check delta ratio since previous synchro (w/ slot time)
                                    for (AbstractChordInter setCh : setChords) {
                                        Rational ratio = deltaRatio(setCh, slotTime, act, actEnd);
                                        logger.debug("Ratio {} at {}", ratio, ch);

                                        if (ratio == null) {
                                            continue;
                                        } else if (ZERO.equals(ratio)) {
                                            continue;
                                        } else if (THREE_OVER_TWO.equals(ratio)) {
                                            final AbstractChordInter ref = mapping.ref(setCh);
                                            if (ref != null) {
                                                final Rational lastSync = lastSynchro(setCh, act);
                                                logger.debug("T2 for {} since {}", setCh, lastSync);
                                                shrinkVoice(setCh, ref.getVoice(), lastSync);
                                            }
                                        } else if (TWO_OVER_THREE.equals(ratio)) {
                                            final Rational lastSync = lastSynchro(act, setCh);
                                            logger.debug("T3 for {} since {}", act, lastSync);
                                            shrinkVoice(act, null, lastSync);
                                        } else if (shrinkTripletRun(setChords, slotTime, act, actEnd)) {
                                            // The voices now meet at the earlier time
                                            narrow.setTimeOffset(
                                                    (slotTime.compareTo(actEnd) > 0) ? actEnd
                                                            : slotTime);
                                            done = false;

                                            continue Iteration;
                                        } else {
                                            // Discard
                                            if (blackList.contains(pair)) {
                                                break Iteration; // It's useless to keep trying
                                            }

                                            blackList.add(pair);
                                            done = false;

                                            continue Iteration;
                                        }
                                    }
                                } else {
                                    // Discard
                                    if (blackList.contains(pair)) {
                                        break Iteration; // It's useless to keep trying
                                    }

                                    blackList.add(pair);
                                    done = false;

                                    continue Iteration;
                                }
                            }
                        }
                    }
                }

                // Check each narrow slot time is known
                if (!checkSlotTime()) {
                    done = false;
                }

                if (done) {
                    applyMapping(); // Apply the mapping for real
                }
            }
        }

        //------------------//
        // startLateEntries //
        //------------------//
        /**
         * Start in a voice of its own each rookie known to enter while a chord is held, so
         * that its run ends with the held chord.
         */
        private void startLateEntries ()
        {
            for (AbstractChordInter ch : rookies) {
                final LateEntry entry = lateEntries.get(ch);

                if ((entry == null) || (ch.getVoice() != null)) {
                    continue;
                }

                final Rational start = entry.start();

                if (start != null) {
                    final Voice voice = (entry.previous() != null) ? entry.previous().getVoice()
                            : null;

                    if (voice != null) {
                        ch.setVoice(voice);
                    } else {
                        measure.addVoice(new Voice(ch, measure));
                    }

                    ch.setAndPushTime(start);
                }
            }
        }

        //-----------------------//
        // mergeWithPreviousSlot //
        //-----------------------//
        /**
         * Try to merge this slot (containing just one rookie with no time offset)
         * with previous slot if it contains a chord EQUAL to rookie.
         *
         * @param rookie the single rookie to deal with
         * @return true if success
         */
        private boolean mergeWithPreviousSlot (AbstractChordInter rookie)
        {
            final CompoundSlot prevSlot = slots.get(slot.id - 2);

            for (AbstractChordInter ch : prevSlot.getChords()) {
                final Rel rel = narrowSlotsRetriever.getRel(ch, rookie);

                if (rel == Rel.EQUAL) {
                    final Rational timeOffset = ch.getTimeOffset();

                    if (timeOffset != null) {
                        prevSlot.getChords().add(rookie);
                        rookie.setAndPushTime(timeOffset);

                        for (CompoundSlot sl : slots.subList(slot.id, slots.size())) {
                            sl.setId(sl.getId() - 1);
                        }

                        slots.remove(slot);

                        return true;
                    }
                }
            }

            return false;
        }

        //-------------//
        // lateMapping //
        //-------------//
        /**
         * Report a mapping of the provided narrow slot that starts its chord too late or too
         * early: not after the previous slots, or after another voice left free has ended.
         * <p>
         * Chords of a hand may continue a voice of the other hand, as in arpeggios across the
         * staves, and a voice may leave gaps with no rest printed.
         *
         * @param narrow  the narrow slot
         * @param actives the active chords
         * @return the first such pair, or null
         */
        private ChordPair lateMapping (MeasureSlot narrow,
                                       List<AbstractChordInter> actives)
        {
            Rational previous = null;

            for (CompoundSlot prev : slots.subList(0, slot.id - 1)) {
                for (MeasureSlot member : prev.getMembers()) {
                    final Rational time = member.getTimeOffset();

                    if ((time != null) && ((previous == null) || (time.compareTo(previous) > 0))) {
                        previous = time;
                    }
                }
            }

            final List<ChordPair> pairs = mapping.pairsOf(narrow.getChords());

            for (ChordPair pair : pairs) {
                final Rational end = pair.active.getEndTime();

                if ((end == null) || nextList.contains(pair) || blackList.contains(pair)) {
                    continue;
                }

                if ((previous != null) && (end.compareTo(previous) <= 0)) {
                    return pair;
                }

                for (AbstractChordInter other : actives) {
                    final Rational otherEnd = other.getEndTime();

                    if ((other != pair.active) && (otherEnd != null) && !isMapped(other)
                            && !blackList.contains(new ChordPair(pair.rookie, other, null))
                            && (otherEnd.compareTo(end) < 0) && ((previous == null) || (otherEnd
                                    .compareTo(previous) > 0))) {
                        return pair;
                    }
                }
            }

            return null;
        }

        //----------//
        // isMapped //
        //----------//
        /**
         * Tell whether an active chord is taken by the current mapping.
         */
        private boolean isMapped (AbstractChordInter active)
        {
            for (ChordPair pair : mapping.pairs) {
                if (pair.active == active) {
                    return true;
                }
            }

            return false;
        }

        //-----------------//
        // purgeRookiesSet //
        //-----------------//
        /**
         * Purge rookies which have voice already set (via tie or beam group).
         */
        private void purgeRookiesSet ()
        {
            for (Iterator<AbstractChordInter> it = rookies.iterator(); it.hasNext();) {
                AbstractChordInter ch = it.next();
                Voice voice = ch.getVoice();

                if (voice != null) {
                    it.remove();
                }
            }
        }

        //---------------//
        // readSlotTimes //
        //---------------//
        /**
         * Report the different chord time values as found in the provided narrow slot.
         *
         * @param narrowSlot the narrow slot to inspect
         * @return the map of times found
         */
        private TreeMap<Rational, List<AbstractChordInter>> readSlotTimes (MeasureSlot narrowSlot)
        {
            final TreeMap<Rational, List<AbstractChordInter>> times = new TreeMap<>();

            for (AbstractChordInter chord : narrowSlot.getChords()) {
                final Rational time = chord.getTimeOffset();

                if (time != null) {
                    List<AbstractChordInter> list = times.get(time);

                    if (list == null) {
                        times.put(time, list = new ArrayList<>());
                    }

                    list.add(chord);
                }
            }

            return times;
        }

        //-----------------//
        // retrieveActives //
        //-----------------//
        /**
         * Retrieve all the chords that are still active before current compound slot
         * and could be mapped to slot chords.
         * <p>
         * A chord, belonging to an extinct voice, can still be kept, if there is an
         * explicit NextInVoiceRelation between this chord and a rookie.
         *
         * @return the active chords
         */
        private List<AbstractChordInter> retrieveActives ()
        {
            final Rational measureDuration = measure.getStack().getExpectedDuration();
            final List<AbstractChordInter> actives = new ArrayList<>();

            for (Voice voice : measure.getVoices()) {
                if (voice.isMeasureRest()) {
                    continue;
                }

                final AbstractChordInter lastChord = voice.getLastChord();

                // Make sure there is some time left after lastChord end
                if (measureDuration != null) {
                    final Rational lastChordEnd = lastChord.getEndTime();

                    if ((lastChordEnd != null) && lastChordEnd.compareTo(measureDuration) >= 0) {
                        if (!implicitTuplets) {
                            continue;
                        } else {
                            // Consider the current count of chords in voice
                            final int chordNb = voice.getChords().size();
                            if (chordNb == 1) {
                                continue;
                            }
                        }
                    }
                }

                // Make sure voice lastChord slot precedes this slot
                if (lastChord.getSlot().compareTo(slot) > 0) {
                    // Unless a rookie is explicitly next in voice to an earlier chord of it,
                    // whose beam group gave the voice to its later chords already
                    final AbstractChordInter previous = explicitPrevious(voice);

                    if (previous != null) {
                        actives.add(previous);
                    }

                    continue;
                }

                if (!extinctVoices.contains(voice)) {
                    actives.add(lastChord);
                } else {
                    // Keep extinct voice chord with an explicit next voice relation to a rookie
                    for (ChordPair p : nextList) {
                        if ((p.active == lastChord) && (rookies.contains(p.rookie))) {
                            actives.add(lastChord);

                            break;
                        }
                    }
                }
            }

            return actives;
        }

        //------------------//
        // explicitPrevious //
        //------------------//
        /**
         * Report the chord of a voice, before this slot, that a rookie is explicitly next to.
         *
         * @param voice the voice at hand
         * @return the chord a rookie follows by a NextInVoice relation, or null
         */
        private AbstractChordInter explicitPrevious (Voice voice)
        {
            for (ChordPair p : nextList) {
                final AbstractChordInter prev = p.active;

                if (rookies.contains(p.rookie) && (prev.getVoice() == voice)
                        && (prev.getSlot() != null) && (prev.getSlot().compareTo(slot) < 0)
                        && (prev.getSig().getRelation(prev, p.rookie, NextInVoiceRelation.class)
                                != null)) {
                    return prev;
                }
            }

            return null;
        }

        //-----------//
        // shrunkEnd //
        //-----------//
        /**
         * Report where the active chord ends, once the implicit tuplet that a tuplet chord of
         * the slot calls for has shrunk its voice.
         * <p>
         * In Debussy's first Arabesque, bar 5, the bass eighths that go on after a marked
         * triplet are an unmarked triplet: the last one ends past the measure until shrunk.
         *
         * @param setChords the slot chords whose time is set
         * @param slotTime  the slot time
         * @param act       the active chord
         * @param actEnd    its end time as of now
         * @return the slot time if a tuplet will make the active voice end there, else actEnd
         */
        private Rational shrunkEnd (List<AbstractChordInter> setChords,
                                    Rational slotTime,
                                    AbstractChordInter act,
                                    Rational actEnd)
        {
            if (implicitTuplets && !actEnd.equals(slotTime)) {
                for (AbstractChordInter setCh : setChords) {
                    if ((setCh.getTupletFactor() != null) && TWO_OVER_THREE.equals(
                            deltaRatio(setCh, slotTime, act, actEnd))) {
                        return slotTime;
                    }
                }
            }

            return actEnd;
        }

        //------------//
        // timesUntil //
        //------------//
        /**
         * Report the history of time values in the voice the provided chord is set to
         * (or mapped to), without a tuplet.
         *
         * @param chord the provided chord
         * @return voice history until this chord
         */
        private List<Rational> timesUntil (AbstractChordInter chord)
        {
            final List<Rational> list = new ArrayList<>();
            Voice voice = chord.getVoice();

            if (voice == null) {
                // A chord absent from the mapping has no ref, fall back to an explicit relation
                final AbstractChordInter ref = (mapping != null) ? mapping.ref(chord) : null;
                final AbstractChordInter prev = (ref != null) ? ref : prevInVoice(chord);

                if (prev != null) {
                    voice = prev.getVoice();
                }
            }

            if (voice != null) {
                for (AbstractChordInter ch : voice.getChords()) {
                    final Rational time = ch.getTimeOffset();

                    if (time != null && !ch.hasTuplet()) {
                        list.add(time);
                    }

                    if (ch == chord) {
                        break;
                    }
                }
            }

            return list;
        }
    }
}
