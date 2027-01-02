//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                      S t a c k R h y t h m                                     //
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

import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.math.Rational;
import org.audiveris.omr.score.TimeRational;
import org.audiveris.omr.math.GeoUtil;
import org.audiveris.omr.sheet.DurationFactor;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.rhythm.MeasureRhythm.LateEntry;
import org.audiveris.omr.sheet.vector.VectorChecker;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AbstractChordInter;
import org.audiveris.omr.sig.inter.AbstractTimeInter;
import org.audiveris.omr.sig.inter.AugmentationDotInter;
import org.audiveris.omr.sig.inter.BeamGroupInter;
import org.audiveris.omr.sig.inter.HeadChordInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.inter.RestChordInter;
import org.audiveris.omr.sig.inter.TupletInter;
import org.audiveris.omr.sig.inter.WordInter;
import org.audiveris.omr.sig.relation.AugmentationRelation;
import org.audiveris.omr.sig.relation.NextInVoiceRelation;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.sig.relation.SameTimeRelation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeMap;

/**
 * Class <code>StackRhythm</code> computes the rhythm content of a given MeasureStack.
 * <p>
 * This class builds the time slots and voices that result from stack content, and checks for the
 * "time correctness" of the stack.
 *
 * @author Hervé Bitteur
 */
public class StackRhythm
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Logger logger = LoggerFactory.getLogger(StackRhythm.class);

    /** Chords closer than this, in interlines, are at the same abscissa. */
    private static final double SAME_ABSCISSA = 0.25;

    /**
     * Alternative voice penalties {noLink, stemDiffTwo, staffDiff}, tried in turn on a stack
     * whose rhythm is not correct with the standard ones (60, 6, 20).
     * They favor voices following stem direction, or staying in their staff, or new voices.
     */
    private static final int[][] VOICE_TUNINGS = {
            { 60, 40, 20 },
            { 60, 6, 60 },
            { 60, 40, 60 },
            { 30, 6, 20 },
            { 100, 6, 20 } };

    //~ Instance fields ----------------------------------------------------------------------------

    /** The dedicated measure stack. */
    private final MeasureStack stack;

    /** Measures to read without implicit tuplets: they came out short with them. */
    private final Set<Measure> noImplicit = new LinkedHashSet<>();

    /** Measures to read with beam groups as implicit tuplets: they came out long without. */
    private final Map<Measure, List<List<AbstractChordInter>>> forced = new LinkedHashMap<>();

    /** The factors of the forced groups with a printed number. */
    private final Map<List<AbstractChordInter>, DurationFactor> forcedFactors =
            new IdentityHashMap<>();

    /** Measures to read mapping each chord to the voice ending first: off their time otherwise. */
    private final Set<Measure> strict = new LinkedHashSet<>();

    /** The strict measures whose forced tuplets go with them. */
    private final Set<Measure> strictForced = new LinkedHashSet<>();

    /** Measures to read with runs entering while a chord is held: off their time otherwise. */
    private final Map<Measure, Map<AbstractChordInter, LateEntry>> lateEntries =
            new LinkedHashMap<>();

    /** The time in force, as the page reading found it, if known. */
    private TimeRational time;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new <code>StackRhythm</code> object.
     *
     * @param stack the measure stack to process
     */
    public StackRhythm (MeasureStack stack)
    {
        this.stack = stack;
    }

    //~ Methods ------------------------------------------------------------------------------------

    //----------------------//
    // checkStavesAreFilled //
    //----------------------//
    /**
     * Except in "merged grand staff" case, no staff should be left empty.
     *
     * @return true if OK
     */
    private boolean checkStavesAreFilled ()
    {
        // Use a temporary map: (staff -> chords)
        Map<Staff, List<AbstractChordInter>> map = new LinkedHashMap<>();

        for (Staff staff : stack.getSystem().getStaves()) {
            if (!staff.isTablature()) {
                map.put(staff, new ArrayList<>());
            }
        }

        // Populate map of staves with installed chords
        for (Measure measure : stack.getMeasures()) {
            for (AbstractChordInter chord : measure.getStandardChords()) {
                for (Staff staff : chord.getStaves()) {
                    map.get(staff).add(chord);
                }
            }
        }

        // Look for empty staves
        for (Map.Entry<Staff, List<AbstractChordInter>> entry : map.entrySet()) {
            if (entry.getValue().isEmpty()) {
                logger.info("{} staff#{} is empty", stack, entry.getKey().getId());

                return false;
            }
        }

        return true;
    }

    //-----------//
    // doProcess //
    //-----------//
    /**
     * Try to process stack rhythm.
     *
     * @return OK if successful
     */
    private boolean doProcess ()
    {
        int best = doProcess(null);

        if (best == 0) {
            return true;
        }

        // Some measure is not correct, try other voice penalties
        int[] bestTuning = null;
        int[] lastTuning = null;

        for (int[] tuning : VOICE_TUNINGS) {
            final int count = doProcess(tuning);
            lastTuning = tuning;

            if (count < best) {
                best = count;
                bestTuning = tuning;

                if (count == 0) {
                    break;
                }
            }
        }

        if (lastTuning != bestTuning) {
            doProcess(bestTuning); // Restore the best attempt
        }

        if (bestTuning != null) {
            logger.debug(
                    "{} rhythm improved by voice tuning {}",
                    stack,
                    Arrays.toString(bestTuning));
        }

        return best == 0;
    }

    /**
     * Process the stack rhythm with the provided voice penalties.
     *
     * @param tuning the specific voice penalties, or null for the standard ones
     * @return the number of abnormal measures
     */
    private int doProcess (int[] tuning)
    {
        stack.resetRhythm();

        // Process measure by measure
        for (Measure measure : stack.getMeasures()) {
            final boolean measureOk = new MeasureRhythm(
                    measure,
                    tuning,
                    !noImplicit.contains(measure),
                    forced.getOrDefault(measure, Collections.emptyList()),
                    forcedFactors,
                    strict.contains(measure),
                    lateEntries.getOrDefault(measure, Collections.emptyMap())).process();

            if (!measureOk) {
                measure.setAbnormal(true);
            }
        }

        generateStackSlots(); // Gather all chords into stack slots

        readStackActualDuration(); // Read stack actual duration

        int abnormals = 0;

        for (Measure measure : stack.getMeasures()) {
            if (measure.isAbnormal()) {
                abnormals++;
            }
        }

        return abnormals;
    }

    //--------------------//
    // generateStackSlots //
    //--------------------//
    /**
     * Using the voices detected in each measure of the stack, dispatch all chords in
     * separate stack-level slots according to their time value.
     */
    private void generateStackSlots ()
    {
        stack.getSlots().clear();

        int slotCount = 0;
        final TreeMap<Rational, List<AbstractChordInter>> times = new TreeMap<>();

        for (Measure measure : stack.getMeasures()) {
            for (Voice voice : measure.getVoices()) {
                if (!voice.isMeasureRest()) {
                    for (AbstractChordInter chord : voice.getChords()) {
                        Rational time = chord.getTimeOffset();

                        if (time != null) {
                            List<AbstractChordInter> list = times.get(time);

                            if (list == null) {
                                times.put(time, list = new ArrayList<>());
                            }

                            list.add(chord);
                        } else {
                            measure.setAbnormal(true);
                        }
                    }
                }
            }
        }

        TreeMap<Rational, Slot> timeToSlot = new TreeMap<>();

        for (Entry<Rational, List<AbstractChordInter>> entry : times.entrySet()) {
            Slot slot = new Slot(++slotCount, stack, entry.getValue());
            slot.setTimeOffset(entry.getKey());
            timeToSlot.put(entry.getKey(), slot);
            stack.getSlots().add(slot);
        }

        for (Measure measure : stack.getMeasures()) {
            for (Voice voice : measure.getVoices()) {
                if (!voice.isMeasureRest()) {
                    for (AbstractChordInter chord : voice.getChords()) {
                        Rational time = chord.getTimeOffset();

                        if (time != null) {
                            Slot slot = timeToSlot.get(time);
                            voice.putSlotInfo(
                                    slot,
                                    new SlotVoice(chord, SlotVoice.ChordStatus.BEGIN));
                        } else {
                            measure.setAbnormal(true);
                        }
                    }

                    voice.completeSlotTable();
                }
            }
        }
    }

    //---------//
    // process //
    //---------//
    /**
     * Determine stack rhythm data (voices and timing), knowing the time in force.
     * <p>
     * A page with no time signature of its own reads its stacks with the time of the pages
     * before, which the stack cannot find by itself.
     *
     * @param expectedDuration The expected duration for this stack, null if not known
     * @param time             The time in force, null if not known
     */
    public void process (Rational expectedDuration,
                         TimeRational time)
    {
        this.time = time;
        process(expectedDuration);
    }

    //---------//
    // process //
    //---------//
    /**
     * Determine stack rhythm data (voices and timing).
     *
     * @param expectedDuration The expected duration for this stack, null if not known
     */
    public void process (Rational expectedDuration)
    {
        stack.setExpectedDuration(expectedDuration);

        for (Measure measure : stack.getMeasures()) {
            TwoNoteTremolos.detect(measure, false, new ArrayList<>());
        }

        try {
            boolean ok = doProcess();

            if (dropBeatTuplets()) {
                ok = doProcess();
            }

            if (dropUnfitTuplets()) {
                ok = doProcess();
            }

            ok = addNumberedTuplets(ok);

            final Map<Measure, Rational> endBefore = new LinkedHashMap<>();
            final Map<Measure, Integer> untimedBefore = new LinkedHashMap<>();

            for (Measure measure : stack.getMeasures()) {
                endBefore.put(measure, longestEnd(measure));
                untimedBefore.put(measure, untimedHeadChords(measure));
            }

            if (addMissedTuplets()) {
                ok = doProcess();

                if (dropUnfitForced(endBefore, untimedBefore)) {
                    ok = doProcess();
                }
            }

            ok = retryOffTime(ok);
            ok = retryOutOfOrder(ok);
            ok = retrySharedDots(ok);
            ok = retryInterleaved(ok);
            ok = retrySideColumns(ok);
            ok = retryLateEntries(ok);
            ok = retryHiddenRests(ok);
            ok = retryEntriesByPlace(ok);
            ok = retryRunsByPlace(ok);

            if (!ok) {
                logger.info("{}{} no correct rhythm", stack.getSystem().getLogPrefix(), stack);
            }
        } catch (Exception ex) {
            logger.warn("StackRhythm error processing {} {}", stack, ex.toString(), ex);
        }
    }

    //--------------------//
    // addNumberedTuplets //
    //--------------------//
    /**
     * Read as tuplets the groups of notes with a printed number other than 3 and 6, such as the
     * 7 of Chopin's Prelude op. 28 no. 15 or the 9 and 11 of Liszt's second Ballade.
     * <p>
     * A number tells how many notes there are, not the time they fill. This is first the time
     * of a power of 2, as 4 for 5 or 7, and 8 for 9 to 15. If the measure does not fit then, a
     * single number gets the time left by the rest of the measure. A measure that still does not
     * fit is read without the numbers, as before.
     *
     * @param ok the current status
     * @return the new status
     */
    private boolean addNumberedTuplets (boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return ok;
        }

        final Map<Rectangle, Integer> numbers = VectorChecker.drawnTupletNumbers(
                stack.getSystem());

        final Set<Integer> counts = VectorChecker.drawnTupletCounts(stack.getSystem().getSheet());

        if (counts.isEmpty()) {
            return ok;
        }

        final List<Measure> numbered = new ArrayList<>();

        for (Measure measure : stack.getMeasures()) {
            final boolean inferred = measure.getStandardChords().stream().anyMatch(
                    c -> (c.getTuplet() != null) && c.getTuplet().isImplicit());

            if (fits(measure, expected) && !inferred) {
                continue;
            }

            final List<List<AbstractChordInter>> groups = numberedGroups(measure, numbers);

            if (groups.isEmpty() && isLong(measure, expected)) {
                // The number may be printed on the first measure only, for a repeated figure
                for (BeamGroupInter bg : measure.getBeamGroups()) {
                    final List<AbstractChordInter> row = new ArrayList<>(bg.getChords());

                    if (counts.contains(row.size()) && isPlainRun(row)
                            && measure.getStandardChords().containsAll(row)) {
                        Collections.sort(row, Inters.byCenterAbscissa);
                        addGroup(groups, row);
                    }
                }
            }

            if (!groups.isEmpty()) {
                for (List<AbstractChordInter> group : groups) {
                    final int count = group.size();
                    final int normal = (count == 4) ? 3 : Integer.highestOneBit(count - 1);
                    forcedFactors.put(group, new DurationFactor(normal, count));
                }

                forced.put(measure, groups);
                numbered.add(measure);
            }
        }

        if (numbered.isEmpty()) {
            return ok;
        }

        ok = doProcess();

        // A single number gets the time left
        boolean adjusted = false;

        for (Measure measure : numbered) {
            final Rational end = longestEnd(measure);

            if (!fits(measure, expected) && (end != null)) {
                adjusted |= adjustFactor(forced.get(measure), expected.minus(end));
            }
        }

        if (adjusted) {
            ok = doProcess();
        }

        // Give up where the measure does not fit
        boolean dropped = false;

        for (Measure measure : numbered) {
            if (fits(measure, expected)) {
                logger.info("{} read with {} printed tuplet numbers", measure, forced.get(measure)
                        .size());
            } else {
                forced.remove(measure).forEach(forcedFactors::remove);
                dropped = true;
            }
        }

        return dropped ? doProcess() : ok;
    }

    //--------------//
    // adjustFactor //
    //--------------//
    /**
     * Change the time filled by the groups of a measure, if they are all played together.
     *
     * @param groups the groups of the measure
     * @param delta  the time to add to them
     * @return true if changed
     */
    private boolean adjustFactor (List<List<AbstractChordInter>> groups,
                                  Rational delta)
    {
        final List<AbstractChordInter> first = groups.get(0);

        if (groups.stream().anyMatch(
                group -> (group.size() != first.size()) || !areTogether(group, first))) {
            return false;
        }

        final DurationFactor old = forcedFactors.get(first);
        final Rational unit = first.get(0).getDurationSansTuplet();
        final Rational normal = delta.divides(unit).plus(old.actualNum);

        if ((normal.den != 1) || (normal.num < 1) || (normal.num >= (2 * first.size()))
                || (normal.num == first.size())) {
            return false;
        }

        for (List<AbstractChordInter> group : groups) {
            forcedFactors.put(group, new DurationFactor(normal.num, group.size()));
        }

        return true;
    }

    //-------------//
    // areTogether //
    //-------------//
    /**
     * Tell whether two groups of chords of the same value span the same abscissa range.
     */
    private boolean areTogether (List<AbstractChordInter> one,
                                 List<AbstractChordInter> two)
    {
        final int maxDx = stack.getSystem().getSheet().getScale().getInterline();

        return (Math.abs(one.get(0).getCenter().x - two.get(0).getCenter().x) <= maxDx)
                && (Math.abs(one.get(one.size() - 1).getCenter().x - two.get(two.size() - 1)
                        .getCenter().x) <= maxDx)
                && one.get(0).getDurationSansTuplet().equals(two.get(0).getDurationSansTuplet());
    }

    //----------------//
    // numberedGroups //
    //----------------//
    /**
     * Report the groups of notes of a measure with a printed tuplet number: as many notes of
     * the same value in a row, with the number in the middle, above or below them.
     * <p>
     * The notes of the other hand, played together with the same count, need no other number.
     *
     * @param measure the measure to check
     * @param numbers the numbers printed in the system, per bounds
     * @return the groups, perhaps none
     */
    private List<List<AbstractChordInter>> numberedGroups (Measure measure,
                                                           Map<Rectangle, Integer> numbers)
    {
        final int interline = stack.getSystem().getSheet().getScale().getInterline();
        final Set<AbstractChordInter> chords = measure.getStandardChords();
        final List<List<AbstractChordInter>> beamed = new ArrayList<>();
        final List<List<AbstractChordInter>> rows = new ArrayList<>();

        for (BeamGroupInter bg : measure.getBeamGroups()) {
            final List<AbstractChordInter> row = new ArrayList<>(bg.getChords());
            row.retainAll(chords);
            beamed.add(row);
        }

        for (Staff staff : measure.getPart().getStaves()) {
            final List<AbstractChordInter> all = new ArrayList<>(chords);
            all.removeIf(c -> c.isRest() || (c.getTopStaff() != staff));
            rows.add(all);

            for (int dir : new int[]{-1, 1}) {
                final List<AbstractChordInter> voice = new ArrayList<>(all);
                voice.removeIf(c -> c.getStemDir() != dir);
                rows.add(voice);
            }
        }

        final List<List<AbstractChordInter>> groups = new ArrayList<>();

        for (Map.Entry<Rectangle, Integer> entry : numbers.entrySet()) {
            final Rectangle box = entry.getKey();
            List<AbstractChordInter> best = bestRun(beamed, box, entry.getValue(), interline);

            if (best == null) {
                best = bestRun(rows, box, entry.getValue(), interline);
            }

            if (best != null) {
                addGroup(groups, best);

                for (List<AbstractChordInter> row : beamed) {
                    if ((row.size() == best.size()) && isPlainRun(row) && areTogether(row, best)) {
                        addGroup(groups, row);
                    }
                }
            }
        }

        return groups;
    }

    //----------//
    // addGroup //
    //----------//
    private static void addGroup (List<List<AbstractChordInter>> groups,
                                  List<AbstractChordInter> group)
    {
        if (groups.stream().allMatch(other -> Collections.disjoint(other, group))) {
            groups.add(new ArrayList<>(group));
        }
    }

    //---------//
    // bestRun //
    //---------//
    /**
     * Report the run of chords which is best centered on a tuplet number.
     *
     * @param rows      the rows of chords to choose from
     * @param box       the bounds of the number
     * @param count     its value
     * @param interline the staff interline
     * @return the best run, or null
     */
    private static List<AbstractChordInter> bestRun (List<List<AbstractChordInter>> rows,
                                                     Rectangle box,
                                                     int count,
                                                     int interline)
    {
        List<AbstractChordInter> best = null;
        double bestDist = Double.MAX_VALUE;

        for (List<AbstractChordInter> row : rows) {
            Collections.sort(row, Inters.byCenterAbscissa);

            for (int i = 0; i <= (row.size() - count); i++) {
                final List<AbstractChordInter> run = row.subList(i, i + count);

                if (!isPlainRun(run)) {
                    continue;
                }

                final double dx = Math.abs(((run.get(0).getCenter().x + run.get(count - 1)
                        .getCenter().x) / 2.0) - box.getCenterX());
                int top = Integer.MAX_VALUE;
                int bottom = Integer.MIN_VALUE;

                for (AbstractChordInter chord : run) {
                    final Rectangle b = chord.getBounds();
                    top = Math.min(top, b.y);
                    bottom = Math.max(bottom, b.y + b.height);
                }

                final int dy = Math.max(0, Math.max(top - (box.y + box.height), box.y - bottom));
                final double dist = dx + dy;

                if ((dx <= (1.5 * interline)) && (dy <= (4 * interline)) && (dist < bestDist)) {
                    best = run;
                    bestDist = dist;
                }
            }
        }

        return best;
    }

    //------------//
    // isPlainRun //
    //------------//
    /**
     * Whether chords all have the same value, and no printed tuplet sign.
     */
    private static boolean isPlainRun (List<AbstractChordInter> run)
    {
        final Rational dur = run.get(0).getDurationSansTuplet();

        return (dur != null) && isPlain(run) && run.stream().allMatch(
                c -> dur.equals(c.getDurationSansTuplet()));
    }

    //------------------//
    // addMissedTuplets //
    //------------------//
    /**
     * Read as tuplets the beam groups of 3 or 6 plain notes of a measure that comes out long.
     * <p>
     * A triplet or sextuplet sign is often printed on the first groups only, and an implicit
     * tuplet is inferred only where it removes exactly the excess of a voice. When the
     * reading splits a line of triplets between voices, as the left hand of Debussy's first
     * Arabesque does at a clef change, no voice gets them, and the bar comes out long.
     * Every such group of the measure is read as a tuplet, unless it makes a beat of a
     * compound time such as 6/8 (three eighths, six sixteenths), and kept so only where the
     * measure then fits its time. Three sixteenths make half a beat of 6/8, so they are a
     * triplet, as in La Campanella, where the sign is printed in the first bar only.
     * <p>
     * Conversely, a measure of a compound time that comes out short may hold duplets: two
     * eighths in the time of three in 9/8, as Debussy writes in Clair de lune. Audiveris has
     * no duplet sign to recognize, but reads its "2" as a word: a pair that would make a
     * beat as a duplet and has such a "2" by it is read as one, kept only where the measure
     * then fits its time.
     *
     * @return true if some measure got tuplets, and the stack must be read again
     */
    private boolean addMissedTuplets ()
    {
        final Rational expected = stack.getExpectedDuration();

        final TimeRational current = currentTime();

        if ((expected == null) || stack.isImplicit() || (current == null)) {
            return false;
        }

        // In a compound time, a group that makes a beat is a plain beat
        final boolean compound = isCompound(current);
        final Rational beat = compound ? new Rational(3, current.den) : null;

        final List<Rectangle> twos = compound ? dupletSigns() : Collections.emptyList();
        boolean added = false;

        for (Measure measure : stack.getMeasures()) {
            if (forced.containsKey(measure)) {
                continue; // Already read with printed numbers
            }

            if (compound && isShort(measure, expected)) {
                final List<List<AbstractChordInter>> pairs = plainPairs(measure, beat, twos);

                if (!pairs.isEmpty()) {
                    forced.put(measure, pairs);
                    added = true;
                }

                continue;
            }

            if (!isLong(measure, expected)) {
                // Voices may share out the notes of a beat triplet and the measure still fit
                if (!compound) {
                    final List<List<AbstractChordInter>> triplets = beatTripletsOfFour(
                            measure,
                            new Rational(1, current.den));

                    if (!triplets.isEmpty()) {
                        forced.put(measure, triplets);
                        added = true;
                    }
                }

                continue;
            }

            final List<List<AbstractChordInter>> groups = new ArrayList<>();

            for (List<AbstractChordInter> group : plainGroups(measure)) {
                final Rational total = group.get(0).getDurationSansTuplet().times(group.size());

                if (!total.equals(beat) && !completesBeat(group)) {
                    groups.add(group);
                }
            }

            // Five are a quintuplet only where they fill a beat, not two eighths and a triplet of
            // Chopin's fourth Prelude, and where no triplet could make the measure fit: they would
            // all be given up together, as the sixteenths of a bar of triplets of his Ballade
            final Rational simpleBeat = new Rational(1, current.den);
            groups.removeIf(
                    group -> (group.size() == 5) && !group.get(0).getDurationSansTuplet().times(4)
                            .equals(simpleBeat));

            if (groups.stream().anyMatch(group -> group.size() != 5)) {
                groups.removeIf(group -> group.size() == 5);
            }

            // So is a sextuplet made with a rest: the sixteenth rest and five sixteenths that
            // follow triplets in the same bars of the Ballade are plain
            if (groups.stream().anyMatch(group -> group.size() != 6)) {
                groups.removeIf(StackRhythm::isRestSextuplet);
            }

            if (!groups.isEmpty()) {
                forced.put(measure, groups);
                added = true;
            }
        }

        return added;
    }

    //--------------//
    // retryOffTime //
    //--------------//
    /**
     * Read again the measures still off their time: with strict voices, then with two-note
     * tremolos, then with both. Each measure is kept that way only if it then fits.
     * <p>
     * Read with their whole written duration, the chords of the tremolos made the measure long,
     * and implicit tuplets may have been inferred on them to take the excess off, as in bar 28
     * of Golden Hour. A measure that does not fit with its tremolos is therefore tried again
     * without implicit tuplets.
     *
     * @param ok the current status
     * @return the new status
     */
    private boolean retryOffTime (boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return ok;
        }

        boolean result = ok;

        if (retryStrict(stack.getMeasures())) {
            result = doProcess();

            if (dropUnfitStrict()) {
                result = doProcess();
            }
        }

        final Set<Measure> failed = new LinkedHashSet<>();
        result = retryTremolos(stack.getMeasures(), false, failed, result);

        if (!failed.isEmpty()) {
            result = retryTremolos(new ArrayList<>(failed), true, new LinkedHashSet<>(), result);
        }

        return result;
    }

    //---------------//
    // retryTremolos //
    //---------------//
    /**
     * Read again with two-note tremolos those of the provided measures that are off their
     * time and show some, keeping each measure that way only if it then fits.
     *
     * @param measures        the measures to try
     * @param withoutImplicit true to also read the measures without implicit tuplets
     * @param failed          (output) the measures tried that did not fit
     * @param ok              the current status
     * @return the new status
     */
    private boolean retryTremolos (Collection<Measure> measures,
                                   boolean withoutImplicit,
                                   Set<Measure> failed,
                                   boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();

        // The rests read on the strokes are out of the rhythm during the trial, for good if it works
        final Map<Measure, List<RestChordInter>> tremolos = new LinkedHashMap<>();

        for (Measure measure : measures) {
            final List<RestChordInter> strokes = new ArrayList<>();

            if (withoutImplicit && noImplicit.contains(measure)) {
                continue;
            }

            if (!fits(measure, expected) && TwoNoteTremolos.detect(measure, true, strokes)) {
                measure.hideRestChords(strokes);
                tremolos.put(measure, strokes);

                if (withoutImplicit) {
                    noImplicit.add(measure);
                }
            }
        }

        if (tremolos.isEmpty()) {
            return ok;
        }

        boolean result = doProcess();

        if (retryStrict(tremolos.keySet())) {
            result = doProcess();

            if (dropUnfitStrict()) {
                result = doProcess();
            }
        }

        for (Map.Entry<Measure, List<RestChordInter>> entry : tremolos.entrySet()) {
            final Measure measure = entry.getKey();
            final List<RestChordInter> strokes = entry.getValue();
            final boolean good = fits(measure, expected) && isSequential(measure);
            measure.showRestChords(strokes);

            if (good) {
                logger.info("{} off its time, read with two-note tremolos", measure);

                for (RestChordInter rest : strokes) {
                    rest.remove();
                }
            } else {
                TwoNoteTremolos.detect(measure, false, new ArrayList<>());

                if (withoutImplicit) {
                    noImplicit.remove(measure);
                }

                failed.add(measure);
            }
        }

        return failed.isEmpty() ? result : doProcess();
    }

    //------------------//
    // retryInterleaved //
    //------------------//
    /**
     * Read again the measures still off their time with the chords of two beam groups that
     * alternate across a staff, one on stems up and the other on stems down, as one voice.
     * <p>
     * The bariolage of Bach's Chaconne is written that way: an open A on stems up between the
     * notes of a moving line on stems down, each kind beamed with its own. Neither group shows
     * a rest for the time the other plays, so the second could not start anywhere, and the bar
     * came out half its length with the open A's left out.
     *
     * @param ok the current status
     * @return the new status
     */
    private boolean retryInterleaved (boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return ok;
        }

        final SIGraph sig = stack.getSystem().getSig();
        final Map<Measure, List<Relation>> links = new LinkedHashMap<>();

        for (Measure measure : stack.getMeasures()) {
            if (fits(measure, expected)) {
                continue;
            }

            final List<Relation> added = new ArrayList<>();

            for (List<AbstractChordInter> chain : interleavedChains(measure)) {
                for (int i = 1; i < chain.size(); i++) {
                    final AbstractChordInter prev = chain.get(i - 1);
                    final AbstractChordInter next = chain.get(i);

                    if (sig.getRelation(prev, next, NextInVoiceRelation.class) == null) {
                        final Relation rel = new NextInVoiceRelation();
                        sig.addEdge(prev, next, rel);
                        added.add(rel);
                    }
                }
            }

            if (!added.isEmpty()) {
                links.put(measure, added);
            }
        }

        if (links.isEmpty()) {
            return ok;
        }

        final boolean result = doProcess();
        boolean reverted = false;

        for (Map.Entry<Measure, List<Relation>> entry : links.entrySet()) {
            final Measure measure = entry.getKey();

            if (fits(measure, expected) && isSequential(measure)) {
                logger.info("{} off its time, read with alternating beam groups as one voice",
                        measure);
            } else {
                for (Relation rel : entry.getValue()) {
                    sig.removeEdge(rel);
                }

                reverted = true;
            }
        }

        return reverted ? doProcess() : result;
    }

    //------------------//
    // retryLateEntries //
    //------------------//
    /**
     * Read again the measures still off their time with the runs that enter while a chord
     * stemmed the other way is held as ending with that chord, kept so only where the measure
     * then fits.
     * <p>
     * In piano arrangements, a dotted quarter on a stem up often comes with a lower voice that
     * enters half a beat later on stems down, with no rest printed before it, and the next chord
     * on a stem up follows the dotted quarter: with no voice free, the run had to wait for the
     * end of the held chord, and pushed the rest of the measure too far.
     * <p>
     * Implicit tuplets may have been inferred to take that excess off, so a measure that does
     * not fit is tried again without them.
     *
     * @param ok the current status
     * @return the new status
     */
    private boolean retryLateEntries (boolean ok)
    {
        final Set<Measure> failed = new LinkedHashSet<>();
        final boolean result = retryLateEntries(stack.getMeasures(), false, failed, ok);

        return failed.isEmpty() ? result
                : retryLateEntries(new ArrayList<>(failed), true, new LinkedHashSet<>(), result);
    }

    /**
     * Read again the provided measures with runs entering under held chords.
     *
     * @param measures        the measures to try
     * @param withoutImplicit true to also read the measures without implicit tuplets
     * @param failed          (output) the measures tried that did not fit
     * @param ok              the current status
     * @return the new status
     */
    private boolean retryLateEntries (Collection<Measure> measures,
                                      boolean withoutImplicit,
                                      Set<Measure> failed,
                                      boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return ok;
        }

        final SIGraph sig = stack.getSystem().getSig();
        final Map<Measure, List<Relation>> links = new LinkedHashMap<>();

        for (Measure measure : measures) {
            if (fits(measure, expected) || (withoutImplicit && noImplicit.contains(measure))) {
                continue;
            }

            final Map<AbstractChordInter, LateEntry> entries = new LinkedHashMap<>();
            final List<Relation> added = new ArrayList<>();

            for (Staff staff : measure.getPart().getStaves()) {
                findLateEntries(measure, staff, entries, added);
            }

            if (!entries.isEmpty()) {
                lateEntries.put(measure, entries);
                links.put(measure, added);

                if (withoutImplicit) {
                    noImplicit.add(measure);
                }
            }
        }

        if (links.isEmpty()) {
            return ok;
        }

        final boolean result = doProcess();

        for (Map.Entry<Measure, List<Relation>> entry : links.entrySet()) {
            final Measure measure = entry.getKey();

            if (fits(measure, expected) && isSequential(measure) && (disorder(measure) < 2)) {
                logger.info("{} off its time, read with runs entering under held chords", measure);
            } else {
                lateEntries.remove(measure);

                if (withoutImplicit) {
                    noImplicit.remove(measure);
                }

                for (Relation rel : entry.getValue()) {
                    sig.removeEdge(rel);
                }

                failed.add(measure);
            }
        }

        return failed.isEmpty() ? result : doProcess();
    }

    //---------------------//
    // retryEntriesByPlace //
    //---------------------//
    /**
     * Read again the measures still off their time with the chords that enter while a chord
     * stemmed the other way is held, placed in time by the notes of the other hand around them.
     * It is kept so only where the measure then fits.
     * <p>
     * The left hand of the first page of May's jazz arrangement of Happy Birthday goes on with no
     * gap, while the lower voice of the right hand has a few eighths off the beat, with no rest
     * printed. An eighth between the notes at 0 and 3/8 of the left hand then starts at 1/4.
     *
     * @param ok the current status
     * @return the new status
     */
    private boolean retryEntriesByPlace (boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return ok;
        }

        final SIGraph sig = stack.getSystem().getSig();
        final Map<Measure, List<Relation>> links = new LinkedHashMap<>();

        for (Measure measure : stack.getMeasures()) {
            if (fits(measure, expected) || lateEntries.containsKey(measure)) {
                continue;
            }

            final Map<AbstractChordInter, LateEntry> entries = new LinkedHashMap<>();
            final List<Relation> added = new ArrayList<>();

            for (Staff staff : measure.getPart().getStaves()) {
                findEntriesByPlace(measure, staff, expected, entries, added);
            }

            if (!entries.isEmpty()) {
                lateEntries.put(measure, entries);
                links.put(measure, added);
            }
        }

        if (links.isEmpty()) {
            return ok;
        }

        final boolean result = doProcess();
        boolean dropped = false;

        for (Map.Entry<Measure, List<Relation>> entry : links.entrySet()) {
            final Measure measure = entry.getKey();

            if (fits(measure, expected) && isSequential(measure) && (disorder(measure) < 2)) {
                logger.info("{} off its time, read with entries placed by the other hand", measure);
            } else {
                logger.debug(
                        "{} entries {} not kept, fits:{} sequential:{} disorder:{}",
                        measure,
                        lateEntries.get(measure).values(),
                        fits(measure, expected),
                        isSequential(measure),
                        disorder(measure));
                lateEntries.remove(measure);
                entry.getValue().forEach(sig::removeEdge);
                dropped = true;
            }
        }

        return dropped ? doProcess() : result;
    }

    /**
     * Look in a staff for the chords entering while a chord stemmed the other way is held, and
     * place them by the notes of another staff.
     *
     * @param measure  the measure at hand
     * @param staff    the staff to inspect
     * @param expected the expected duration of measure
     * @param entries  (output) the entries, by first chord
     * @param added    (output) the relations added between consecutive chords of a voice
     */
    private void findEntriesByPlace (Measure measure,
                                     Staff staff,
                                     Rational expected,
                                     Map<AbstractChordInter, LateEntry> entries,
                                     List<Relation> added)
    {
        final Map<AbstractChordInter, Rational> marks = steadyChords(measure, staff, expected);

        if (marks.isEmpty()) {
            return;
        }

        final int sameX = sameAbscissa(measure);
        final List<AbstractChordInter> chords = new ArrayList<>();

        for (AbstractChordInter chord : measure.getStandardChords()) {
            if (chord.getStaff() == staff) {
                chords.add(chord);
            }
        }

        Collections.sort(chords, Inters.byCenterAbscissa);

        AbstractChordInter previous = null;
        Rational end = null; // End of previous group
        final Map<AbstractChordInter, LateEntry> found = new LinkedHashMap<>();
        int next;

        for (int i = 0; i < chords.size(); i = next) {
            final AbstractChordInter holder = chords.get(i);
            next = i + 1;

            if (!isStemmed(holder) || (holder.getBeamGroup() != null)) {
                continue;
            }

            while ((next < chords.size()) && isStemmed(chords.get(next))
                    && (chords.get(next).getStemDir() != holder.getStemDir())) {
                next++;
            }

            final List<AbstractChordInter> run = chords.subList(i + 1, next);

            if (run.isEmpty()
                    || ((run.get(0).getCenter().x - holder.getCenter().x) <= sameX)) {
                continue;
            }

            // Each beam group or single chord is placed by itself
            for (int j = 0, k; j < run.size(); j = k) {
                k = j + 1;

                while ((k < run.size()) && (run.get(j).getBeamGroup() != null)
                        && (run.get(k).getBeamGroup() == run.get(j).getBeamGroup())) {
                    k++;
                }

                final List<AbstractChordInter> group = new ArrayList<>(run.subList(j, k));
                LateEntry entry = placeByMarks(group, marks, previous, expected, sameX);

                if (entry != null) {
                    Rational time = marks.get(entry.holder()).plus(entry.delay());

                    // A voice still busy can't go on with the group
                    if ((end != null) && (time.compareTo(end) < 0)) {
                        entry = new LateEntry(entry.holder(), group, entry.delay(), null);
                    }

                    for (AbstractChordInter chord : group) {
                        time = time.plus(chord.getDuration());
                    }

                    end = time;
                    found.put(group.get(0), entry);
                    previous = group.get(group.size() - 1);
                }
            }

            if (next < chords.size()) {
                linkInVoice(holder, chords.get(next), added);
            }
        }

        if (!found.isEmpty()) {
            entries.putAll(found);

            // The chords of the other hand play one after the other
            AbstractChordInter last = null;

            for (AbstractChordInter mark : marks.keySet()) {
                if (last != null) {
                    linkInVoice(last, mark, added);
                }

                last = mark;
            }
        }
    }

    /**
     * Place a group of chords in time by the chords of the other hand around it.
     * <p>
     * If nothing sounds in the other hand until the group ends, it ends with the next chord of the
     * other hand. Otherwise, it starts halfway between the two chords around it.
     *
     * @param group    the group of chords
     * @param marks    the chords of the other hand, ordered, with their start
     * @param previous the last chord of the previous group of this voice, if any
     * @param expected the expected duration of measure
     * @param sameX    maximum abscissa distance between chords played at once
     * @return the group and its place, or null if not found
     */
    private static LateEntry placeByMarks (List<AbstractChordInter> group,
                                           Map<AbstractChordInter, Rational> marks,
                                           AbstractChordInter previous,
                                           Rational expected,
                                           int sameX)
    {
        final int x = group.get(0).getCenter().x;
        final int xLast = group.get(group.size() - 1).getCenter().x;
        AbstractChordInter before = null;
        AbstractChordInter after = null;
        Rational total = Rational.ZERO;

        for (AbstractChordInter chord : group) {
            if (chord.getDuration() == null) {
                return null;
            }

            total = total.plus(chord.getDuration());
        }

        for (AbstractChordInter mark : marks.keySet()) {
            if (mark.getCenter().x <= (x + sameX)) {
                before = mark;
            } else {
                after = mark;
                break;
            }
        }

        if (before == null) {
            return null;
        }

        Rational delay;

        if (Math.abs(before.getCenter().x - x) <= sameX) {
            delay = Rational.ZERO;
        } else {
            final Rational start = marks.get(before);
            final Rational end = (after != null) ? marks.get(after) : expected;

            if ((after != null) && (xLast >= (after.getCenter().x - sameX))) {
                return null;
            }

            delay = end.minus(start).minus(total);

            if (delay.compareTo(Rational.ZERO) <= 0) {
                if (group.size() > 1) {
                    return null;
                }

                delay = end.minus(start).divides(new Rational(2, 1));
            }
        }

        final Rational last = (previous != null) ? previous.getDuration() : null;

        return new LateEntry(before, group, delay, (last != null) ? previous : null);
    }

    /**
     * Report the chords of another staff which, played one after the other, fill the measure.
     *
     * @param measure  the measure at hand
     * @param staff    the staff to leave out
     * @param expected the expected duration of measure
     * @return the chords of this staff, ordered, each with its start, perhaps empty
     */
    private static Map<AbstractChordInter, Rational> steadyChords (Measure measure,
                                                                   Staff staff,
                                                                   Rational expected)
    {
        final int sameX = sameAbscissa(measure);

        StaffLoop:
        for (Staff other : measure.getPart().getStaves()) {
            if (other == staff) {
                continue;
            }

            final Map<AbstractChordInter, Rational> starts = new LinkedHashMap<>();
            final List<AbstractChordInter> chords = new ArrayList<>();

            for (AbstractChordInter chord : measure.getStandardChords()) {
                if (chord.getStaff() == other) {
                    chords.add(chord);
                }
            }

            Collections.sort(chords, Inters.byCenterAbscissa);

            Rational time = Rational.ZERO;
            int lastX = Integer.MIN_VALUE / 2;

            for (AbstractChordInter chord : chords) {
                final int x = chord.getCenter().x;

                if ((chord.getDuration() == null) || ((x - lastX) <= sameX)) {
                    continue StaffLoop;
                }

                starts.put(chord, time);
                time = time.plus(chord.getDuration());
                lastX = x;
            }

            if ((starts.size() > 1) && time.equals(expected)) {
                return starts;
            }
        }

        return Collections.emptyMap();
    }

    //------------------//
    // retryRunsByPlace //
    //------------------//
    /**
     * Read again the measures still too long with the runs of beamed notes as tuplets that last
     * as long as the notes of the other hand below them, kept so only where the measure then fits.
     * <p>
     * Long runs often get no tuplet number: in bars 78 and 79 of Liszt's La Campanella, 16 thirty
     * seconds are played over the first half of a 6/8 measure, as its left hand tells.
     *
     * @param ok the current status
     * @return the new status
     */
    private boolean retryRunsByPlace (boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return ok;
        }

        final Map<Measure, List<List<AbstractChordInter>>> tried = new LinkedHashMap<>();
        final Map<Measure, List<List<AbstractChordInter>>> before = new LinkedHashMap<>();

        for (Measure measure : stack.getMeasures()) {
            if (fits(measure, expected) || !isLong(measure, expected) || lateEntries.containsKey(
                    measure)) {
                continue;
            }

            final List<List<AbstractChordInter>> groups = new ArrayList<>();

            for (Staff staff : measure.getPart().getStaves()) {
                groups.addAll(runsByPlace(measure, staff, expected));
            }

            if (!groups.isEmpty()) {
                before.put(measure, forced.put(measure, groups));
                tried.put(measure, groups);
            }
        }

        if (tried.isEmpty()) {
            return ok;
        }

        final boolean result = doProcess();
        boolean dropped = false;

        for (Map.Entry<Measure, List<List<AbstractChordInter>>> entry : tried.entrySet()) {
            final Measure measure = entry.getKey();

            if (fits(measure, expected) && isSequential(measure) && (disorder(measure) < 2)) {
                logger.info("{} too long, read with runs placed by the other hand", measure);
            } else {
                logger.debug(
                        "{} {} runs not kept, fits:{} sequential:{} disorder:{}",
                        measure,
                        entry.getValue().size(),
                        fits(measure, expected),
                        isSequential(measure),
                        disorder(measure));
                forced.remove(measure);

                if (before.get(measure) != null) {
                    forced.put(measure, before.get(measure));
                }

                entry.getValue().forEach(forcedFactors::remove);
                dropped = true;
            }
        }

        return dropped ? doProcess() : result;
    }

    /**
     * Look in a staff for the runs of beamed notes that take longer than the notes of the other
     * hand below them, and set their tuplet factor.
     *
     * @param measure  the measure at hand
     * @param staff    the staff to inspect
     * @param expected the expected duration of measure
     * @return the runs found, perhaps none
     */
    private List<List<AbstractChordInter>> runsByPlace (Measure measure,
                                                        Staff staff,
                                                        Rational expected)
    {
        final List<List<AbstractChordInter>> runs = new ArrayList<>();
        final Map<AbstractChordInter, Rational> marks = steadyChords(measure, staff, expected);

        if (marks.isEmpty()) {
            return runs;
        }

        final int sameX = sameAbscissa(measure);
        final Set<AbstractChordInter> chords = measure.getStandardChords();

        for (BeamGroupInter bg : measure.getBeamGroups()) {
            final List<AbstractChordInter> run = new ArrayList<>(bg.getChords());

            if ((run.size() < 3) || !isPlainRun(run) || !chords.containsAll(run)
                    || run.stream().anyMatch(chord -> chord.getStaff() != staff)) {
                continue;
            }

            Collections.sort(run, Inters.byCenterAbscissa);

            final int xLast = run.get(run.size() - 1).getCenter().x;
            AbstractChordInter next = null;

            for (AbstractChordInter chord : chords) {
                final int x = chord.getCenter().x;

                if ((chord.getStaff() == staff) && (x > (xLast + sameX)) && ((next == null)
                        || (x < next.getCenter().x))) {
                    next = chord;
                }
            }

            final Rational start = timeAt(run.get(0), marks, sameX);
            final Rational end = (next != null) ? timeAt(next, marks, sameX) : expected;

            if ((start == null) || (end == null)) {
                continue;
            }

            // A beam may go on from one note of the other hand to the next
            final Map<AbstractChordInter, Rational> notes = new LinkedHashMap<>(marks);
            notes.keySet().removeIf(AbstractChordInter::isRest);

            final List<List<AbstractChordInter>> parts = new ArrayList<>();
            final List<Rational> times = new ArrayList<>();

            for (AbstractChordInter chord : run) {
                final Rational time = parts.isEmpty() ? start : timeAt(chord, notes, sameX);

                if (parts.isEmpty() || (time != null)) {
                    parts.add(new ArrayList<>());
                    times.add(time);
                }

                parts.get(parts.size() - 1).add(chord);
            }

            times.add(end);

            if (!addRuns(parts, times, runs)) {
                addRuns(List.of(run), List.of(start, end), runs);
            }
        }

        return runs;
    }

    /**
     * Set the tuplet factor of each of the consecutive parts of a run.
     *
     * @param parts the parts, from left to right
     * @param times the start of each part, then the end of the last one
     * @param runs  (output) the parts that make tuplets
     * @return false, with nothing set, if a part cannot be a tuplet of its duration
     */
    private boolean addRuns (List<List<AbstractChordInter>> parts,
                             List<Rational> times,
                             List<List<AbstractChordInter>> runs)
    {
        final Map<List<AbstractChordInter>, DurationFactor> factors = new LinkedHashMap<>();

        for (int i = 0; i < parts.size(); i++) {
            final List<AbstractChordInter> part = parts.get(i);
            final int count = part.size();
            final Rational normal = times.get(i + 1).minus(times.get(i)).divides(
                    part.get(0).getDurationSansTuplet());

            if ((normal.den != 1) || (normal.num < 1) || (normal.num > count)) {
                return false;
            }

            if (normal.num < count) {
                if (count < 3) {
                    return false;
                }

                factors.put(part, new DurationFactor(normal.num, count));
            }
        }

        forcedFactors.putAll(factors);
        runs.addAll(factors.keySet());

        return true;
    }

    /**
     * Report the time of the chord of the other hand played at once with a chord.
     *
     * @param chord the chord
     * @param marks the chords of the other hand, with their start
     * @param sameX maximum abscissa distance between chords played at once
     * @return the time found, or null
     */
    private static Rational timeAt (AbstractChordInter chord,
                                    Map<AbstractChordInter, Rational> marks,
                                    int sameX)
    {
        for (Map.Entry<AbstractChordInter, Rational> entry : marks.entrySet()) {
            if (Math.abs(entry.getKey().getCenter().x - chord.getCenter().x) <= sameX) {
                return entry.getValue();
            }
        }

        return null;
    }

    //------------------//
    // retryHiddenRests //
    //------------------//
    /**
     * Read again the measures still too long with their groups of five notes as tuplets, kept so
     * only where the measure then fits.
     * <p>
     * In Debussy's Prelude "Le vent dans la plaine", each beat is a sextuplet whose first note is
     * a rest, or belongs to the other hand, and the rest is not printed: the five notes start one
     * note after the beat. The groups set on their beat are quintuplets. The chords of the other
     * voices set side by side are taken as sounding at once.
     *
     * @param ok the current status
     * @return the new status
     */
    private boolean retryHiddenRests (boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();
        final TimeRational current = currentTime();

        if ((expected == null) || stack.isImplicit() || (current == null) || isCompound(current)) {
            return ok;
        }

        final Rational beat = new Rational(1, current.den);
        final Map<Measure, List<List<AbstractChordInter>>> tried = new LinkedHashMap<>();
        final Map<Measure, List<Relation>> links = new LinkedHashMap<>();
        final Map<Measure, List<List<AbstractChordInter>>> before = new LinkedHashMap<>();

        for (Measure measure : stack.getMeasures()) {
            if (fits(measure, expected) || !isLong(measure, expected) || lateEntries.containsKey(
                    measure) || noImplicit.contains(measure)) {
                continue;
            }

            final List<List<AbstractChordInter>> groups = new ArrayList<>();

            for (List<AbstractChordInter> group : plainGroups(measure)) {
                if ((group.size() >= 5) && group.get(0).getDurationSansTuplet().times(4).equals(
                        beat)) {
                    groups.add(group);
                }
            }

            if (groups.stream().noneMatch(group -> group.size() == 5)) {
                continue;
            }

            groups.sort(Comparator.comparingInt(group -> group.get(0).getCenter().x));

            final Map<AbstractChordInter, LateEntry> entries = new LinkedHashMap<>();
            AbstractChordInter previous = null;

            for (List<AbstractChordInter> group : groups) {
                final AbstractChordInter holder = (group.size() == 5) ? chordOnBeat(measure, group, groups)
                        : null;

                if (holder != null) {
                    final Rational delay = group.get(0).getDurationSansTuplet().times(
                            new Rational(2, 3));
                    entries.put(group.get(0), new LateEntry(holder, group, delay, previous));
                    forcedFactors.put(group, new DurationFactor(4, 6));
                }

                previous = group.get(group.size() - 1);
            }

            // A sextuplet may be kept in a measure that does not fit, see dropUnfitForced
            before.put(measure, forced.put(measure, groups));
            lateEntries.put(measure, entries);
            tried.put(measure, groups);
            links.put(measure, linkSideBySide(measure));
        }

        if (tried.isEmpty()) {
            return ok;
        }

        final boolean result = doProcess();
        boolean dropped = false;

        for (Map.Entry<Measure, List<List<AbstractChordInter>>> entry : tried.entrySet()) {
            final Measure measure = entry.getKey();

            if (fits(measure, expected) && isSequential(measure) && (disorder(measure) < 2)) {
                logger.info("{} off its time, read with groups of five notes", measure);
            } else {
                logger.debug(
                        "{} groups of five {} not kept, fits:{} sequential:{} disorder:{}",
                        measure,
                        lateEntries.get(measure).values(),
                        fits(measure, expected),
                        isSequential(measure),
                        disorder(measure));
                forced.remove(measure);

                if (before.get(measure) != null) {
                    forced.put(measure, before.get(measure));
                }

                lateEntries.remove(measure);
                entry.getValue().forEach(forcedFactors::remove);
                links.get(measure).forEach(stack.getSystem().getSig()::removeEdge);
                dropped = true;
            }
        }

        return dropped ? doProcess() : result;
    }

    /**
     * Report the chord that starts the beat one note before a group of notes, if any.
     *
     * @param measure the measure at hand
     * @param group   the group of notes, from left to right
     * @param groups  all the groups of the measure, whose notes start no beat but their own
     * @return the chord, or null if the group starts on the beat
     */
    private static AbstractChordInter chordOnBeat (Measure measure,
                                                   List<AbstractChordInter> group,
                                                   List<List<AbstractChordInter>> groups)
    {
        final int x = group.get(0).getCenter().x;
        final Rational unit = group.get(0).getDurationSansTuplet();
        final double step = (group.get(group.size() - 1).getCenter().x - x) / (group.size() - 1.0);
        AbstractChordInter best = null;

        for (AbstractChordInter chord : measure.getStandardChords()) {
            if (groups.stream().anyMatch(other -> other.contains(chord))) {
                continue;
            }

            final double dx = (x - chord.getCenter().x) / step;

            if (Math.abs(dx) < 0.6) {
                return null;
            }

            final Rational duration = chord.getDurationSansTuplet();

            if ((chord.getClass() == HeadChordInter.class) && (dx > 0) && (dx <= 1.5)
                    && (duration != null) && (duration.compareTo(unit) > 0) && ((best == null)
                            || (chord.getCenter().x > best.getCenter().x))) {
                best = chord;
            }
        }

        return best;
    }

    /**
     * Look in a staff for the runs entering while a chord stemmed the other way is held.
     * <p>
     * The run goes until the next chord stemmed as the held one, or until the end of measure,
     * and no rest is printed in between.
     *
     * @param measure the measure at hand
     * @param staff   the staff to inspect
     * @param entries (output) the late entries, by first chord of the run
     * @param added   (output) the relations added between consecutive chords of a voice
     */
    private void findLateEntries (Measure measure,
                                  Staff staff,
                                  Map<AbstractChordInter, LateEntry> entries,
                                  List<Relation> added)
    {
        final int sameX = sameAbscissa(measure);
        final List<AbstractChordInter> chords = new ArrayList<>();

        for (AbstractChordInter chord : measure.getStandardChords()) {
            if (chord.getStaff() == staff) {
                chords.add(chord);
            }
        }

        Collections.sort(chords, Inters.byCenterAbscissa);

        int next;

        for (int i = 0; i < chords.size(); i = next) {
            final AbstractChordInter holder = chords.get(i);
            next = i + 1;

            if (!isStemmed(holder) || (holder.getBeamGroup() != null)) {
                continue;
            }

            while ((next < chords.size()) && isStemmed(chords.get(next))
                    && (chords.get(next).getStemDir() != holder.getStemDir())) {
                next++;
            }

            final List<AbstractChordInter> run = new ArrayList<>(chords.subList(i + 1, next));

            if (run.isEmpty()
                    || ((run.get(0).getCenter().x - holder.getCenter().x) <= sameX)
                    || ((next < chords.size()) && !isStemmed(chords.get(next)))) {
                continue;
            }

            entries.put(run.get(0), new LateEntry(holder, run));

            for (int j = 1; j < run.size(); j++) {
                linkInVoice(run.get(j - 1), run.get(j), added);
            }

            if (next < chords.size()) {
                linkInVoice(holder, chords.get(next), added);
            }
        }
    }

    private static boolean isStemmed (AbstractChordInter chord)
    {
        return (chord.getClass() == HeadChordInter.class) && (chord.getStemDir() != 0);
    }

    private static void linkInVoice (AbstractChordInter prev,
                                     AbstractChordInter next,
                                     List<Relation> added)
    {
        final SIGraph sig = prev.getSig();
        final boolean beamed = (prev.getBeamGroup() != null)
                && (prev.getBeamGroup() == next.getBeamGroup());

        if (!beamed && (sig.getRelation(prev, next, NextInVoiceRelation.class) == null)) {
            final Relation rel = new NextInVoiceRelation();
            sig.addEdge(prev, next, rel);
            added.add(rel);
        }
    }

    //------------------//
    // retrySideColumns //
    //------------------//
    /**
     * Read again the measures still off their time with the chords stemmed the same way
     * whose heads stand side by side as sounding at once, kept so only where the measure
     * then fits.
     * <p>
     * A voice stemmed the same way as another one in the same column is shifted aside, by a
     * whole head where pitches are far apart, as in the multiple stops of Bach's Chaconne:
     * read one after the other, the chords make the bar too long. Consecutive chords can be
     * spaced as tightly in a crowded bar, hence the check on the time.
     *
     * @param ok the current status
     * @return the new status
     */
    private boolean retrySideColumns (boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return ok;
        }

        final SIGraph sig = stack.getSystem().getSig();
        final Map<Measure, List<Relation>> links = new LinkedHashMap<>();

        for (Measure measure : stack.getMeasures()) {
            if (fits(measure, expected)) {
                continue;
            }

            final List<Relation> added = linkSideBySide(measure);

            if (!added.isEmpty()) {
                links.put(measure, added);
            }
        }

        if (links.isEmpty()) {
            return ok;
        }

        final boolean result = doProcess();
        boolean reverted = false;

        for (Map.Entry<Measure, List<Relation>> entry : links.entrySet()) {
            final Measure measure = entry.getKey();

            if (fits(measure, expected) && isSequential(measure)) {
                logger.info("{} off its time, read with heads side by side as one column",
                        measure);
            } else {
                for (Relation rel : entry.getValue()) {
                    sig.removeEdge(rel);
                }

                reverted = true;
            }
        }

        return reverted ? doProcess() : result;
    }

    /**
     * Link as sounding at once the chords of a measure whose heads stand side by side.
     *
     * @param measure the measure at hand
     * @return the relations added, perhaps none
     */
    private List<Relation> linkSideBySide (Measure measure)
    {
        final SIGraph sig = stack.getSystem().getSig();
        final List<AbstractChordInter> chords = new ArrayList<>();

        for (AbstractChordInter chord : measure.getStandardChords()) {
            if ((chord.getClass() == HeadChordInter.class) && (chord.getStem() != null)
                    && (chord.getStemDir() != 0)) {
                chords.add(chord);
            }
        }

        Collections.sort(chords, Inters.byCenterAbscissa);

        final List<Relation> added = new ArrayList<>();

        for (int i = 0; i < chords.size(); i++) {
            for (AbstractChordInter other : chords.subList(i + 1, chords.size())) {
                final AbstractChordInter chord = chords.get(i);

                if (sideBySide(chord, other) && sig.getAllEdges(chord, other).isEmpty()
                        && sig.getAllEdges(other, chord).isEmpty()) {
                    final Relation rel = new SameTimeRelation();
                    sig.addEdge(chord, other, rel);
                    added.add(rel);
                }
            }
        }

        return added;
    }

    /**
     * Tell whether two chords on one staff, stemmed the same way on stems of their own and
     * not beamed together, have heads that touch or overlap horizontally.
     */
    private static boolean sideBySide (AbstractChordInter one,
                                       AbstractChordInter two)
    {
        if ((one.getStaff() != two.getStaff()) || (one.getStemDir() != two.getStemDir())
                || (one.getStem() == two.getStem())
                || ((one.getBeamGroup() != null) && (one.getBeamGroup() == two.getBeamGroup()))) {
            return false;
        }

        for (Inter n1 : one.getNotes()) {
            for (Inter n2 : two.getNotes()) {
                final Rectangle b1 = n1.getBounds();
                final Rectangle b2 = n2.getBounds();

                if (4 * GeoUtil.xGap(b1, b2) <= Math.min(b1.width, b2.width)) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * The chords, in order, of each pair of beam groups of a measure that alternate across
     * one staff with opposite stems.
     */
    private static List<List<AbstractChordInter>> interleavedChains (Measure measure)
    {
        final List<List<AbstractChordInter>> chains = new ArrayList<>();
        final Set<Staff> alternating = new LinkedHashSet<>();

        // A whole staff alternating takes precedence over the pairs of groups within it
        for (Staff staff : measure.getPart().getStaves()) {
            final List<AbstractChordInter> chain = staffAlternation(measure, staff);

            if (chain != null) {
                chains.add(chain);
                alternating.add(staff);
            }
        }

        final List<BeamGroupInter> groups = new ArrayList<>(measure.getBeamGroups());

        for (int i = 0; i < groups.size(); i++) {
            for (int j = i + 1; j < groups.size(); j++) {
                final List<AbstractChordInter> chain = alternation(
                        measure,
                        groups.get(i).getChords(),
                        groups.get(j).getChords());

                if ((chain != null) && !alternating.contains(chain.get(0).getStaff())) {
                    chains.add(chain);
                }
            }
        }

        return chains;
    }

    /**
     * The plain head chords of a measure on one staff in abscissa order, if they are all of
     * one value, at least 4 and beamed in several groups, and their stems alternate up and
     * down; null otherwise.
     * <p>
     * Two chords stemmed apart at the start make a double stop, whose chord stemmed like the
     * next one is left out.
     * The bariolage is often beamed in pairs, a single note flagged, rather than as two groups.
     */
    private static List<AbstractChordInter> staffAlternation (Measure measure,
                                                              Staff staff)
    {
        final List<AbstractChordInter> all = new ArrayList<>();

        for (AbstractChordInter chord : measure.getStandardChords()) {
            if (chord.getStaff() == staff) {
                if ((chord.getClass() != HeadChordInter.class) || (chord.getStemDir() == 0)) {
                    return null;
                }

                all.add(chord);
            }
        }

        if (all.size() < 5) {
            return null;
        }

        Collections.sort(all, Inters.byCenterAbscissa);

        // A double stop at start
        final AbstractChordInter c0 = all.get(0);
        final AbstractChordInter c1 = all.get(1);

        if ((c0.getStemDir() != c1.getStemDir())
                && (Math.abs(c0.getCenter().x - c1.getCenter().x) < staff.getSpecificInterline())) {
            all.remove((c0.getStemDir() == all.get(2).getStemDir()) ? 0 : 1);
        }

        final Rational dur = all.get(0).getDurationSansTuplet();
        final Set<BeamGroupInter> groups = new LinkedHashSet<>();

        for (int i = 0; i < all.size(); i++) {
            final AbstractChordInter chord = all.get(i);

            if ((dur == null) || !dur.equals(chord.getDurationSansTuplet())
                    || ((i > 0) && (chord.getStemDir() == all.get(i - 1).getStemDir()))) {
                return null;
            }

            if (chord.getBeamGroup() != null) {
                groups.add(chord.getBeamGroup());
            }
        }

        return (groups.size() >= 2) ? all : null;
    }

    /**
     * The chords of two beam groups in abscissa order, if they are plain head chords of the
     * measure on one staff, the stems of each group go one way, the other's the other way,
     * and the chords alternate between the groups; null otherwise.
     */
    private static List<AbstractChordInter> alternation (Measure measure,
                                                         List<AbstractChordInter> one,
                                                         List<AbstractChordInter> two)
    {
        final Set<AbstractChordInter> chords = measure.getStandardChords();
        final Staff staff = one.get(0).getStaff();
        final int dir = one.get(0).getStemDir();
        final List<AbstractChordInter> all = new ArrayList<>(one);
        all.addAll(two);

        if ((staff == null) || (dir == 0)) {
            return null;
        }

        for (AbstractChordInter chord : all) {
            if (!chords.contains(chord) || (chord.getClass() != HeadChordInter.class)
                    || (chord.getStaff() != staff)
                    || (chord.getStemDir() != (one.contains(chord) ? dir : -dir))) {
                return null;
            }
        }

        Collections.sort(all, Inters.byCenterAbscissa);

        for (int i = 1; i < all.size(); i++) {
            if (one.contains(all.get(i)) == one.contains(all.get(i - 1))) {
                return null;
            }

            // Chords stacked over one another are two voices at one time, not an alternation
            final Rectangle b1 = ((HeadChordInter) all.get(i - 1)).getHeadsBounds();
            final Rectangle b2 = ((HeadChordInter) all.get(i)).getHeadsBounds();

            if (2 * GeoUtil.xGap(b1, b2) < Math.min(b1.width, b2.width)) {
                return null;
            }
        }

        return all;
    }

    //-----------------//
    // retrySharedDots //
    //-----------------//
    /**
     * Read again the measures still off their time with the dot of each head shared by two
     * chords given to the other chord, kept so only where the measure then fits.
     * <p>
     * A head shared by a beamed eighth and a dotted quarter of another voice has one dot,
     * which the beam group does not always tell the owner of, as in the Moderato of Chopin's
     * first Ballade: given to the eighth, it makes the bar an eighth's half too long.
     * <p>
     * A dot the beam group places is kept: in the last movement of Beethoven's Moonlight
     * sonata, four 32nds sharing their heads with longer flagged notes make an eighth only
     * without the dot, and a bar read wrong elsewhere could fit with the dot on a 32nd.
     *
     * @param ok the current status
     * @return the new status
     */
    private boolean retrySharedDots (boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return ok;
        }

        final SIGraph sig = stack.getSystem().getSig();
        final Map<Measure, List<HeadInter[]>> moves = new LinkedHashMap<>();

        for (Measure measure : stack.getMeasures()) {
            if (fits(measure, expected)) {
                continue;
            }

            final List<HeadInter[]> pairs = new ArrayList<>();

            for (AbstractChordInter chord : measure.getStandardChords()) {
                for (Inter note : chord.getNotes()) {
                    if ((note instanceof HeadInter head) && (head.getMirror() instanceof HeadInter
                            mirror) && (mirror.getChord() != null) && (head
                                    .getFirstAugmentationDot() != null) && (mirror
                                            .getFirstAugmentationDot() == null)
                            && (AugmentationDotInter.dottedByBeamGroup(head, mirror) != head)) {
                        // The beam group of the shorter chord, when it tells, is trusted
                        pairs.add(new HeadInter[] { head, mirror });
                    }
                }
            }

            if (!pairs.isEmpty()) {
                moves.put(measure, pairs);
            }
        }

        if (moves.isEmpty()) {
            return ok;
        }

        // The dots counted before the moves, to be set back exactly where a move is reverted
        final Map<AbstractChordInter, Integer> counts = new LinkedHashMap<>();

        for (List<HeadInter[]> pairs : moves.values()) {
            for (HeadInter[] pair : pairs) {
                for (HeadInter head : pair) {
                    counts.putIfAbsent(head.getChord(), head.getChord().getDotsNumber());
                }

                moveDot(sig, pair[0], pair[1]);

                // A chord whose other heads have no dot does not take the dot: both chords
                // then keep the dots they were read with
                if (pair[1].getChord().getDotsNumber() <= counts.get(pair[1].getChord())) {
                    restoreDots(pair, counts);
                }
            }
        }

        final boolean result = doProcess();
        boolean reverted = false;

        for (Map.Entry<Measure, List<HeadInter[]>> entry : moves.entrySet()) {
            if (fits(entry.getKey(), expected)) {
                logger.info("{} off its time, read with the dot of a shared head moved", entry
                        .getKey());
            } else {
                for (HeadInter[] pair : entry.getValue()) {
                    moveDot(sig, pair[1], pair[0]);
                    restoreDots(pair, counts);
                }

                reverted = true;
            }
        }

        return reverted ? doProcess() : result;
    }

    /**
     * Set back the dots counted for the chords of a pair of heads before a dot was moved.
     */
    private static void restoreDots (HeadInter[] pair,
                                     Map<AbstractChordInter, Integer> counts)
    {
        for (HeadInter head : pair) {
            head.getChord().setDotsNumber(counts.get(head.getChord()));
        }
    }

    /**
     * Give the dot of a head to another head.
     */
    private static void moveDot (SIGraph sig,
                                 HeadInter from,
                                 HeadInter to)
    {
        final AugmentationDotInter dot = from.getFirstAugmentationDot();

        if (dot == null) {
            return;
        }

        for (Relation rel : new ArrayList<>(sig.getAllEdges(dot, from))) {
            if (rel instanceof AugmentationRelation) {
                sig.removeEdge(rel);
            }
        }

        sig.addEdge(dot, to, new AugmentationRelation());

        // The relation counts the dots of its chord only when added by hand.
        // The move may be reverted, so no dot of a chord that disagrees with it is deleted
        for (HeadInter head : new HeadInter[] { from, to }) {
            if (head.getChord() != null) {
                head.getChord().countDots(false);
            }
        }
    }

    //-----------------//
    // retryOutOfOrder //
    //-----------------//
    /**
     * Read again the measures whose chords do not go on in time as they go on across the page.
     * <p>
     * Such a measure may well add up: a chord continuing the wrong voice, or implicit tuplets
     * where none is printed, leaves its total right but plays notes at the wrong time.
     * It is tried with strict voices, without implicit tuplets, then with both, and kept that
     * way only if it then fits its time, in order. Chords at one abscissa with different times
     * are not enough to doubt the voices, a missed dot does that too: strict voices are not
     * tried, and in a measure that fits already most of these chords must keep their time.
     *
     * @param ok the current status
     * @return the new status
     */
    private boolean retryOutOfOrder (boolean ok)
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return ok;
        }

        final List<Measure> remaining = new ArrayList<>();
        final Map<Measure, Map<AbstractChordInter, Rational>> slight = new LinkedHashMap<>();

        for (Measure measure : stack.getMeasures()) {
            final int disorder = disorder(measure);

            if ((disorder > 0) && !strict.contains(measure) && !noImplicit.contains(measure)) {
                remaining.add(measure);

                if (disorder == 1) {
                    slight.put(
                            measure,
                            fits(measure, expected) ? startTimes(measure) : Collections.emptyMap());
                }
            }
        }

        if (remaining.isEmpty()) {
            return ok;
        }

        boolean result = ok;
        final boolean[][] trials = {{true, false}, {false, true}, {true, true}};

        for (boolean[] trial : trials) {
            for (Measure measure : remaining) {
                if (!trial[0] || !slight.containsKey(measure)) {
                    setRetry(strict, measure, trial[0]);
                    setRetry(noImplicit, measure, trial[1]);
                }
            }

            result = doProcess();

            for (Iterator<Measure> it = remaining.iterator(); it.hasNext();) {
                final Measure measure = it.next();

                if ((!trial[0] || !slight.containsKey(measure)) && fits(measure, expected)
                        && isSequential(measure) && (disorder(measure) == 0)
                        && (!slight.containsKey(measure) || keepsMost(measure, slight.get(measure)))) {
                    logger.info("{} out of order, read again", measure);
                    it.remove();
                }
            }

            if (remaining.isEmpty()) {
                return result;
            }
        }

        for (Measure measure : remaining) {
            strict.remove(measure);
            noImplicit.remove(measure);
        }

        return doProcess();
    }

    private static Map<AbstractChordInter, Rational> startTimes (Measure measure)
    {
        final Map<AbstractChordInter, Rational> times = new LinkedHashMap<>();

        for (AbstractChordInter chord : voicedChords(measure)) {
            times.put(chord, chord.getTimeOffset());
        }

        return times;
    }

    //-----------//
    // keepsMost //
    //-----------//
    /**
     * Tell whether, wherever chords at one abscissa had different times, most of them have kept
     * theirs.
     *
     * @param measure the measure read again
     * @param before  the time of each chord before
     * @return false if more of them have moved than kept their time
     */
    private static boolean keepsMost (Measure measure,
                                      Map<AbstractChordInter, Rational> before)
    {
        final int sameX = sameAbscissa(measure);
        final List<AbstractChordInter> chords = voicedChords(measure);

        for (int i = 0; i < chords.size(); i++) {
            final int x = chords.get(i).getCenter().x;
            final Set<Rational> times = new LinkedHashSet<>();
            int kept = 0;
            int moved = 0;

            for (AbstractChordInter chord : chords.subList(i, chords.size())) {
                if ((chord.getCenter().x - x) > sameX) {
                    break;
                }

                final Rational time = before.get(chord);

                if (time != null) {
                    times.add(time);

                    if (time.equals(chord.getTimeOffset())) {
                        kept++;
                    } else {
                        moved++;
                    }
                }
            }

            if ((times.size() > 1) && (moved > kept)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Report the chords of a measure, measure rests apart, from left to right.
     */
    private static List<AbstractChordInter> voicedChords (Measure measure)
    {
        final List<AbstractChordInter> chords = new ArrayList<>();

        for (Voice voice : measure.getVoices()) {
            if (!voice.isMeasureRest()) {
                chords.addAll(voice.getChords());
            }
        }

        chords.sort(Comparator.comparingInt(chord -> chord.getCenter().x));

        return chords;
    }

    private static int sameAbscissa (Measure measure)
    {
        return (int) Math.rint(
                SAME_ABSCISSA * measure.getStack().getSystem().getSheet().getInterline());
    }

    private static void setRetry (Set<Measure> set,
                                  Measure measure,
                                  boolean on)
    {
        if (on) {
            set.add(measure);
        } else {
            set.remove(measure);
        }
    }

    //----------//
    // disorder //
    //----------//
    /**
     * Tell how the chords of a measure go against the page.
     *
     * @return 0 if they are in order, 1 if chords at one abscissa differ in time, 2 if a chord
     *         further right than another starts before it
     */
    private static int disorder (Measure measure)
    {
        final int sameX = sameAbscissa(measure);
        Rational latest = null;
        int latestX = 0;
        int disorder = 0;

        for (AbstractChordInter chord : voicedChords(measure)) {
            final Rational start = chord.getTimeOffset();

            if (start != null) {
                final int x = chord.getCenter().x;
                final int order = (latest != null) ? start.compareTo(latest) : 0;

                if ((order != 0) && ((x - latestX) <= sameX)) {
                    disorder = 1;
                } else if (order < 0) {
                    return 2;
                }

                if (order >= 0) {
                    latest = start;
                    latestX = x;
                }
            }
        }

        return disorder;
    }

    //-------------//
    // retryStrict //
    //-------------//
    /**
     * Read again, mapping each chord to the voice ending first, the measures still off
     * their time.
     * <p>
     * Voice mapping favors a voice of the same staff, even one that ends later. Across an
     * arpeggio going from one hand to the other, or a voice with gaps and no rest printed, that
     * puts chords too late. In a measure that comes out long, the beam groups of 3 or 6 are also
     * read as tuplets, whose sign may be printed on the first group only.
     * Each measure is kept that way only if it then fits.
     *
     * @return true if some measure is to be read again
     */
    private boolean retryStrict (Collection<Measure> measures)
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return false;
        }

        final TimeRational current = currentTime();
        final Rational beat = ((current != null) && isCompound(current)) ? new Rational(
                3,
                current.den) : null;

        boolean added = false;

        for (Measure measure : measures) {
            if (!fits(measure, expected) && !measure.getStandardChords().isEmpty()) {
                strict.add(measure);
                added = true;

                if (isLong(measure, expected) && !forced.containsKey(measure)) {
                    final List<List<AbstractChordInter>> groups = new ArrayList<>();

                    for (List<AbstractChordInter> group : plainGroups(measure)) {
                        final Rational total = group.get(0).getDurationSansTuplet().times(group
                                .size());

                        if (!total.equals(beat)) {
                            groups.add(group);
                        }
                    }

                    if (!groups.isEmpty()) {
                        forced.put(measure, groups);
                        strictForced.add(measure);
                    }
                }
            }
        }

        return added;
    }

    //-----------------//
    // dropUnfitStrict //
    //-----------------//
    /**
     * Give up the strict reading of a measure that still does not fit its time with it.
     *
     * @return true if some measure gave it up, and the stack must be read again
     */
    private boolean dropUnfitStrict ()
    {
        final Rational expected = stack.getExpectedDuration();
        boolean dropped = false;

        for (Measure measure : new ArrayList<>(strict)) {
            if (fits(measure, expected) && isSequential(measure)) {
                logger.info("{} off its time, read with strict voices", measure);
            } else {
                strict.remove(measure);

                if (strictForced.remove(measure)) {
                    forced.remove(measure);
                }

                dropped = true;
            }
        }

        return dropped;
    }

    //--------------//
    // isSequential //
    //--------------//
    /**
     * Whether, in every voice of a measure, each chord starts once the previous one has ended.
     * Otherwise two chords can share a slot of the voice, and one of them gets lost.
     */
    private static boolean isSequential (Measure measure)
    {
        for (Voice voice : measure.getVoices()) {
            Rational end = null;

            for (AbstractChordInter chord : voice.getChords()) {
                final Rational start = chord.getTimeOffset();

                if ((start == null) || ((end != null) && (start.compareTo(end) < 0))) {
                    return false;
                }

                end = chord.getEndTime();
            }
        }

        return true;
    }

    //-----------------//
    // dropUnfitForced //
    //-----------------//
    /**
     * Give up the tuplets added to a measure that still does not fit its time with them, unless
     * they are all of 6 chords, a less doubtful reading than 3, and make it better: it ends no
     * later, no more head chords are left without a time, and either fewer are or its excess is
     * at least halved.
     * A chord without a time is not exported at all, and a misread chord of the other hand, say,
     * should not cost the tuplets of this one.
     *
     * @param endBefore     the end of each measure before
     * @param untimedBefore the count of untimed head chords of each measure before
     * @return true if some measure lost them, and the stack must be read again
     */
    private boolean dropUnfitForced (Map<Measure, Rational> endBefore,
                                     Map<Measure, Integer> untimedBefore)
    {
        final Rational expected = stack.getExpectedDuration();
        boolean dropped = false;

        for (Measure measure : new ArrayList<>(forced.keySet())) {
            if (fits(measure, expected)) {
                logger.info("{} off its time without tuplets, read with {}", measure, forced.get(measure)
                        .size());
            } else if (forced.get(measure).stream().allMatch(group -> group.size() == 6) && isBetter(
                    measure,
                    expected,
                    endBefore.get(measure),
                    untimedBefore.get(measure))) {
                logger.info("{} still off its time, better read with {}", measure, forced.get(
                        measure).size());
            } else {
                forced.remove(measure);
                dropped = true;
            }
        }

        return dropped;
    }

    private static boolean isBetter (Measure measure,
                                     Rational expected,
                                     Rational endBefore,
                                     int untimedBefore)
    {
        final Rational end = longestEnd(measure);
        final int untimed = untimedHeadChords(measure);

        if ((end == null) || (endBefore == null) || (end.compareTo(endBefore) > 0)
                || (untimed > untimedBefore)) {
            return false;
        }

        return (untimed < untimedBefore) || (end.minus(expected).times(2).compareTo(
                endBefore.minus(expected)) <= 0);
    }

    private static int untimedHeadChords (Measure measure)
    {
        int count = 0;

        for (AbstractChordInter chord : measure.getStandardChords()) {
            if (!chord.isRest() && ((chord.getVoice() == null) || (chord.getTimeOffset() == null))) {
                count++;
            }
        }

        return count;
    }

    private static Rational longestEnd (Measure measure)
    {
        Rational longest = null;

        for (Voice voice : measure.getVoices()) {
            final AbstractChordInter last = voice.isMeasureRest() ? null : voice.getLastChord();
            final Rational end = (last != null) ? last.getEndTime() : null;

            if ((end != null) && ((longest == null) || (end.compareTo(longest) > 0))) {
                longest = end;
            }
        }

        return longest;
    }

    //------//
    // fits //
    //------//
    /**
     * Whether every chord of a measure is timed, every voice ends on or before its expected
     * duration and one on it.
     */
    private static boolean fits (Measure measure,
                                 Rational expected)
    {
        for (AbstractChordInter chord : measure.getStandardChords()) {
            if ((chord.getVoice() == null) || (chord.getTimeOffset() == null)) {
                return false;
            }
        }

        Rational longest = null;

        for (Voice voice : measure.getVoices()) {
            if (voice.isMeasureRest()) {
                continue;
            }

            final AbstractChordInter last = voice.getLastChord();
            final Rational end = (last != null) ? last.getEndTime() : null;

            if ((end == null) || (end.compareTo(expected) > 0)) {
                return false;
            }

            if ((longest == null) || (end.compareTo(longest) > 0)) {
                longest = end;
            }
        }

        return expected.equals(longest);
    }

    //-------------//
    // currentTime //
    //-------------//
    /**
     * The time of the stack, as inferred, or else as given by the page reading or by a time
     * signature earlier in the page, if any.
     */
    private TimeRational currentTime ()
    {
        if (stack.getInferredTime() != null) {
            return stack.getInferredTime();
        }

        if (time != null) {
            return time;
        }

        final AbstractTimeInter ts = stack.getCurrentTimeSignature();

        return (ts != null) ? ts.getTimeRational() : null;
    }

    //--------//
    // isLong //
    //--------//
    /**
     * Whether some voice of a measure ends after its expected duration.
     */
    private static boolean isLong (Measure measure,
                                   Rational expected)
    {
        for (Voice voice : measure.getVoices()) {
            final AbstractChordInter last = voice.getLastChord();
            final Rational end = (last != null) ? last.getEndTime() : null;

            if ((end != null) && (end.compareTo(expected) > 0)) {
                return true;
            }
        }

        return false;
    }

    //---------------//
    // completesBeat //
    //---------------//
    /**
     * Whether a group starts off the grid of twice its chord value, as after a rest of one
     * value, and ends on the grid of four: it then completes a plain beat and is no tuplet,
     * which would start on the grid.
     * In Chopin's Fantaisie-Impromptu, three sixteenths after a sixteenth rest make a beat
     * against the sextuplets of the other hand.
     */
    private static boolean completesBeat (List<AbstractChordInter> group)
    {
        final Rational start = group.get(0).getTimeOffset();
        final Rational dur = group.get(0).getDurationSansTuplet();

        if ((start == null) || (dur == null)) {
            return false;
        }

        final Rational end = start.plus(dur.times(group.size()));

        return (start.divides(dur.times(2)).den != 1) && (end.divides(dur.times(4)).den == 1);
    }

    //------------//
    // plainPairs //
    //------------//
    /**
     * The pairs of chords of a measure that could be unmarked duplets: 2 chords of equal
     * duration, without a tuplet sign, that make a beat as a duplet. A pair is either a beam
     * group of 2, or 2 unbeamed chords (a rest and a flagged eighth, say) that follow each
     * other in a voice from the start of a beat.
     * <p>
     * A "2" must be printed by the pair, or by a pair that starts at the same time: both
     * hands play the duplet, and the "2" of one of them may not be read.
     */
    private List<List<AbstractChordInter>> plainPairs (Measure measure,
                                                       Rational beat,
                                                       List<Rectangle> twos)
    {
        final Set<AbstractChordInter> chords = measure.getStandardChords();
        final List<List<AbstractChordInter>> candidates = new ArrayList<>();

        for (BeamGroupInter bg : measure.getBeamGroups()) {
            final List<AbstractChordInter> pair = new ArrayList<>(bg.getChords());

            if ((pair.size() == 2) && isDuplet(pair, chords, beat)) {
                Collections.sort(pair, Inters.byCenterAbscissa);
                candidates.add(pair);
            }
        }

        for (Voice voice : measure.getVoices()) {
            final List<AbstractChordInter> seq = voice.getChords();

            for (int i = 0; i < (seq.size() - 1); i++) {
                final List<AbstractChordInter> pair = List.of(seq.get(i), seq.get(i + 1));
                final Rational start = pair.get(0).getTimeOffset();

                if ((pair.get(0).getBeamGroup() == null) && (pair.get(1).getBeamGroup() == null)
                        && (start != null) && (start.divides(beat).den == 1)
                        && isDuplet(pair, chords, beat)) {
                    candidates.add(pair);
                    i++;
                }
            }
        }

        final Set<Rational> markedStarts = new LinkedHashSet<>();

        for (List<AbstractChordInter> pair : candidates) {
            if (isMarked(pair, twos)) {
                markedStarts.add(pair.get(0).getTimeOffset());
            }
        }

        final List<List<AbstractChordInter>> pairs = new ArrayList<>();

        for (List<AbstractChordInter> pair : candidates) {
            if (markedStarts.contains(pair.get(0).getTimeOffset())) {
                pairs.add(pair);
            }
        }

        return pairs;
    }

    //----------------//
    // isBracketedTwo //
    //----------------//
    /**
     * Tell whether a word is a digit 2 read along with the bracket of a tuplet sign: the
     * bracket sides come out as bars or as letters l and 1, its lines as underscores.
     *
     * @param value the word value
     * @return true if so
     */
    private static boolean isBracketedTwo (String value)
    {
        return (value != null) && (value.contains("_2") || value.contains("2_"))
                && value.replaceAll("[|_lI1\\[\\]-]", "").equals("2");
    }

    //-------------//
    // dupletSigns //
    //-------------//
    /**
     * The bounds of the words "2" of the system, the duplet signs it may hold.
     * <p>
     * On a scan, the text reader may take the bracket of the sign along with its digit, and read
     * "|_2_|" or "l_2_|" (Debussy's Clair de lune, bar 17): such a word is a duplet sign too.
     */
    private List<Rectangle> dupletSigns ()
    {
        final List<Rectangle> boxes = new ArrayList<>();

        for (Inter inter : stack.getSystem().getSig().inters(WordInter.class)) {
            final String value = ((WordInter) inter).getValue();

            if ("2".equals(value) || isBracketedTwo(value)) {
                boxes.add(inter.getBounds());
            }
        }

        return boxes;
    }

    //----------//
    // isMarked //
    //----------//
    /**
     * Whether a "2" is printed by a pair of chords: over its span, at most two interlines
     * above or below it.
     */
    private boolean isMarked (List<AbstractChordInter> pair,
                              List<Rectangle> twos)
    {
        final int interline = stack.getSystem().getSheet().getScale().getInterline();
        final Rectangle box = pair.get(0).getBounds().union(pair.get(1).getBounds());
        box.grow(interline, 2 * interline);

        return twos.stream().anyMatch(box::intersects);
    }

    //----------//
    // isDuplet //
    //----------//
    /**
     * Whether 2 chords of the measure, of equal duration and without a tuplet sign, would
     * make a beat as a duplet: two notes in the time of three.
     */
    private static boolean isDuplet (List<AbstractChordInter> pair,
                                     Set<AbstractChordInter> chords,
                                     Rational beat)
    {
        Rational dur = null;

        for (AbstractChordInter chord : pair) {
            final TupletInter tuplet = chord.getTuplet();
            final Rational d = chord.getDurationSansTuplet();

            if (!chords.contains(chord) || ((tuplet != null) && !tuplet.isImplicit())
                    || (d == null) || ((dur != null) && !dur.equals(d))) {
                return false;
            }

            dur = d;
        }

        return dur.times(3).equals(beat);
    }

    //-----------------//
    // isRestSextuplet //
    //-----------------//
    private static boolean isRestSextuplet (List<AbstractChordInter> group)
    {
        return (group.size() == 6) && group.get(0).isRest();
    }

    //-------------//
    // plainGroups //
    //-------------//
    /**
     * The beam groups of a measure that could be unmarked tuplets: 3, 5 or 6 chords, all in
     * the measure, of equal duration and without a tuplet sign. Five make a quintuplet, as the
     * five sixteenths that close a run of Beethoven's Pathetique.
     * <p>
     * In a beam group of 4, three chords of equal duration and a fourth of twice it, first or
     * last, the three could make a triplet that, with the fourth, fills a beat: three sixteenths
     * and an eighth, as in Debussy's second Arabesque.
     * <p>
     * A beam group of 2 or 5 right after a rest of their duration could make, with the rest, a
     * triplet or a sextuplet: a sixteenth rest and five sixteenths, in the runs of Tchaikovsky's
     * January, whose sextuplet sign is printed on the first only.
     * <p>
     * In a beam group of 6 whose other half is a triplet, the plain half could be one too: two
     * triplets of sixteenths beamed together, whose first "3" was not read, as in Zimmer's
     * Interstellar.
     */
    private static List<List<AbstractChordInter>> plainGroups (Measure measure)
    {
        final Set<AbstractChordInter> chords = measure.getStandardChords();
        final List<List<AbstractChordInter>> groups = new ArrayList<>();

        for (BeamGroupInter bg : measure.getBeamGroups()) {
            List<AbstractChordInter> group = new ArrayList<>(bg.getChords());

            if (group.size() == 4) {
                Collections.sort(group, Inters.byCenterAbscissa);
                group = tripletOfFour(group);

                if (group == null) {
                    continue;
                }
            } else if (group.size() == 2) {
                group = withRestBefore(group, chords);

                if (group == null) {
                    continue;
                }
            }

            if (group.size() == 5) {
                final List<AbstractChordInter> six = withRestBefore(group, chords);

                if (six != null) {
                    group = six;
                }
            } else if (group.size() == 6) {
                final List<AbstractChordInter> half = plainHalfOfSix(group);

                if (half != null) {
                    group = half;
                }
            }

            if ((group.size() != 3) && (group.size() != 5) && (group.size() != 6)) {
                continue;
            }

            Rational dur = null;
            boolean plain = true;

            for (AbstractChordInter chord : group) {
                final TupletInter tuplet = chord.getTuplet();
                final Rational d = chord.getDurationSansTuplet();

                if (!chords.contains(chord) || ((tuplet != null) && !tuplet.isImplicit())
                        || (d == null) || ((dur != null) && !dur.equals(d))) {
                    plain = false;
                    break;
                }

                dur = d;
            }

            if (plain) {
                Collections.sort(group, Inters.byCenterAbscissa);
                groups.add(group);
            }
        }

        return groups;
    }

    //----------------//
    // plainHalfOfSix //
    //----------------//
    /**
     * In a beam group of 6 chords, the first or last 3 with no tuplet when the other 3 make a
     * triplet.
     *
     * @param six the 6 chords of a beam group
     * @return the 3 plain chords, or null
     */
    private static List<AbstractChordInter> plainHalfOfSix (List<AbstractChordInter> six)
    {
        final List<AbstractChordInter> sorted = new ArrayList<>(six);
        Collections.sort(sorted, Inters.byCenterAbscissa);

        final List<AbstractChordInter> first = sorted.subList(0, 3);
        final List<AbstractChordInter> last = sorted.subList(3, 6);

        if (isPlain(first) && isTriplet(last)) {
            return new ArrayList<>(first);
        }

        if (isPlain(last) && isTriplet(first)) {
            return new ArrayList<>(last);
        }

        return null;
    }

    private static boolean isPlain (List<AbstractChordInter> chords)
    {
        return chords.stream().allMatch(c -> (c.getTuplet() == null) || c.getTuplet()
                .isImplicit());
    }

    private static boolean isTriplet (List<AbstractChordInter> chords)
    {
        final TupletInter tuplet = chords.get(0).getTuplet();

        return (tuplet != null) && !tuplet.isImplicit() && (tuplet.getShape()
                == Shape.TUPLET_THREE) && chords.stream().allMatch(c -> c.getTuplet() == tuplet);
    }

    //--------------------//
    // beatTripletsOfFour //
    //--------------------//
    /**
     * The beam groups of 4 chords of a measure, three of equal duration and a fourth of twice
     * it, that start on a beat and fill it only if the three make a triplet: three sixteenths
     * and an eighth in a quarter beat.
     * <p>
     * Read plain, they last a beat and a quarter, and the next notes of the line may go to
     * another voice, so that the measure fits with notes played at the wrong time.
     *
     * @param measure the measure to inspect
     * @param beat    the beat duration of the simple time
     * @return the three chords of each such group
     */
    private static List<List<AbstractChordInter>> beatTripletsOfFour (Measure measure,
                                                                     Rational beat)
    {
        final Set<AbstractChordInter> chords = measure.getStandardChords();
        final List<List<AbstractChordInter>> triplets = new ArrayList<>();

        for (BeamGroupInter bg : measure.getBeamGroups()) {
            final List<AbstractChordInter> four = new ArrayList<>(bg.getChords());

            if ((four.size() != 4) || !chords.containsAll(four)
                    || four.stream().anyMatch(c -> c.getTuplet() != null)) {
                continue;
            }

            Collections.sort(four, Inters.byCenterAbscissa);
            final List<AbstractChordInter> three = tripletOfFour(four);
            final Rational start = four.get(0).getTimeOffset();

            if ((three == null) || (start == null)) {
                continue;
            }

            final Rational d = three.get(0).getDurationSansTuplet();

            // The three as a triplet, with the fourth, fill the beat they start on
            if (d.times(4).equals(beat) && (start.divides(beat).den == 1)) {
                triplets.add(three);
            }
        }

        return triplets;
    }

    //----------------//
    // withRestBefore //
    //----------------//
    /**
     * A beam group of equal chords, right after a rest of their duration: the rest and the
     * group could make a tuplet, as a rest and two eighths in a triplet beat of Beethoven's
     * Pathetique. Notes are beamed by the beat, so a plain group that follows a rest would
     * stand off it, with nothing to beam to.
     *
     * @param group  the chords of a beam group
     * @param chords the standard chords of the measure
     * @return the rest and the chords of the group, or null
     */
    private static List<AbstractChordInter> withRestBefore (List<AbstractChordInter> group,
                                                            Set<AbstractChordInter> chords)
    {
        final List<AbstractChordInter> sorted = new ArrayList<>(group);
        Collections.sort(sorted, Inters.byCenterAbscissa);

        final AbstractChordInter first = sorted.get(0);
        final Rational d = first.getDurationSansTuplet();
        final int x = first.getCenter().x;
        AbstractChordInter before = null;

        // The closest chord before the group in its staff
        for (AbstractChordInter chord : chords) {
            if ((chord.getTopStaff() == first.getTopStaff()) && !group.contains(chord)) {
                final int cx = chord.getCenter().x;

                if ((cx < x) && ((before == null) || (cx > before.getCenter().x))) {
                    before = chord;
                }
            }
        }

        if ((d == null) || (before == null)) {
            return null;
        }

        // A rest of the other voice may stand over a long note at about the same abscissa, as
        // an eighth rest over a half note in the left hand of Liszt's third Consolation
        if (!before.isRest()) {
            final int interline = first.getSig().getSystem().getSheet().getInterline();
            final int bx = before.getCenter().x;
            AbstractChordInter rest = null;

            for (AbstractChordInter chord : chords) {
                if (chord.isRest() && (chord.getTopStaff() == first.getTopStaff())
                        && !group.contains(chord)) {
                    final int cx = chord.getCenter().x;

                    if ((cx < x) && (cx >= (bx - interline)) && ((rest == null) || (cx > rest
                            .getCenter().x))) {
                        rest = chord;
                    }
                }
            }

            before = rest;
        }

        if ((before == null) || !d.equals(before.getDurationSansTuplet())) {
            return null;
        }

        sorted.add(0, before);

        return sorted;
    }

    //---------------//
    // tripletOfFour //
    //---------------//
    /**
     * In 4 chords ordered by abscissa, the 3 of equal duration next to a fourth of twice it.
     *
     * @return the 3 chords, or null
     */
    private static List<AbstractChordInter> tripletOfFour (List<AbstractChordInter> four)
    {
        final Rational[] d = new Rational[4];

        for (int i = 0; i < 4; i++) {
            d[i] = four.get(i).getDurationSansTuplet();

            if (d[i] == null) {
                return null;
            }
        }

        if (d[0].equals(d[1]) && d[1].equals(d[2]) && d[3].equals(d[0].times(2))) {
            return new ArrayList<>(four.subList(0, 3));
        }

        if (d[1].equals(d[2]) && d[2].equals(d[3]) && d[0].equals(d[1].times(2))) {
            return new ArrayList<>(four.subList(1, 4));
        }

        return null;
    }

    //-----------------//
    // dropBeatTuplets //
    //-----------------//
    /**
     * Drop the triplet signs of a measure that comes out short, where the notes they embrace
     * make a beat of a compound time.
     * <p>
     * Three eighths make a beat of 12/8 with no sign: a "3" over them is a fingering, such as
     * the one in the first bar of Chopin's Nocturne op. 9 no. 2.
     *
     * @return true if some measure lost tuplets, and the stack must be read again
     */
    private boolean dropBeatTuplets ()
    {
        final Rational expected = stack.getExpectedDuration();
        final TimeRational current = currentTime();

        if ((expected == null) || stack.isImplicit() || (current == null) || !isCompound(
                current)) {
            return false;
        }

        final Rational beat = new Rational(3, current.den);
        boolean dropped = false;

        for (Measure measure : stack.getMeasures()) {
            if (!isShort(measure, expected)) {
                continue;
            }

            for (TupletInter tuplet : new ArrayList<>(measure.getTuplets())) {
                if (tuplet.isImplicit() || tuplet.isManual()
                        || (tuplet.getShape() != Shape.TUPLET_THREE)) {
                    continue;
                }

                Rational total = Rational.ZERO;

                for (AbstractChordInter chord : tuplet.getChords()) {
                    final Rational d = chord.getDurationSansTuplet();
                    total = (d != null) ? total.plus(d) : Rational.MAX_VALUE;
                }

                if (total.equals(beat)) {
                    logger.info("{} short with {} over a beat, read without it", measure, tuplet);
                    tuplet.remove();
                    dropped = true;
                }
            }
        }

        return dropped;
    }

    //------------------//
    // dropUnfitTuplets //
    //------------------//
    /**
     * Drop the tuplets of a measure that comes out short with them and fits the bar
     * without them.
     * <p>
     * A bar shorter than its time is not flagged, so tuplets that are not there go
     * unnoticed: the implicit triplets inferred over a dotted eighth and three sixteenths of
     * Für Elise, or a fingering "3" read as a triplet, each took a third off their notes.
     * When every voice then ends on the bar once the tuplets are dropped, the implicit ones
     * are not inferred again, and if that is not enough the tuplet signs go too.
     * <p>
     * Another voice may already end on the bar, as the left hand of bar 5 of Chopin's Nocturne
     * op. 9 no. 2 under two fingerings "3": the tuplets are then dropped only if each voice
     * holding them ends on the bar without them.
     *
     * @return true if some measure lost tuplets, and the stack must be read again
     */
    private boolean dropUnfitTuplets ()
    {
        final Rational expected = stack.getExpectedDuration();

        if ((expected == null) || stack.isImplicit()) {
            return false;
        }

        boolean dropped = false;

        for (Measure measure : stack.getMeasures()) {
            final Set<TupletInter> tuplets = measure.getTuplets();

            if (tuplets.isEmpty()) {
                continue;
            }

            final boolean onBar;

            if (isShort(measure, expected)) {
                onBar = false;
            } else if (isPartlyShort(measure, expected)) {
                onBar = true;
            } else {
                continue;
            }

            final List<TupletInter> implicits = new ArrayList<>();

            for (TupletInter tuplet : tuplets) {
                if (tuplet.isImplicit()) {
                    implicits.add(tuplet);
                }
            }

            if (!implicits.isEmpty() && fitsWithout(measure, implicits, expected, onBar)) {
                logger.info("{} short with implicit tuplets, read without them", measure);
                noImplicit.add(measure);
                dropped = true;
            } else if (fitsWithout(measure, tuplets, expected, onBar)) {
                logger.info("{} short with tuplets {}, read without them", measure, tuplets);
                noImplicit.add(measure);

                for (TupletInter tuplet : new ArrayList<>(tuplets)) {
                    if (!tuplet.isImplicit()) {
                        tuplet.remove();
                    }
                }

                dropped = true;
            }
        }

        return dropped;
    }

    //-------------//
    // fitsWithout //
    //-------------//
    /**
     * Whether, with the provided tuplets dropped, every voice of a measure ends on or before
     * its expected duration and one on it, and chords printed one above the other in different
     * voices still start together.
     * <p>
     * The slots of the current reading are not used for that check: wrong tuplets can put
     * together chords that are not aligned, as in bar 5 of Chopin's Nocturne op. 9 no. 2,
     * where a fingering "3" made a sixteenth start with the left hand chord printed before it.
     * <p>
     * A voice that starts within the measure starts with a chord of another voice printed
     * above or below its first chord (or else in its first slot), which the dropped tuplets
     * may move: a left hand voice starting under a right hand note moves with it.
     *
     * @param onBar true to also require each voice holding a dropped tuplet to end on the bar
     */
    private static boolean fitsWithout (Measure measure,
                                        Collection<TupletInter> tuplets,
                                        Rational expected,
                                        boolean onBar)
    {
        Rational longest = null;
        final Map<AbstractChordInter, Rational> starts = new LinkedHashMap<>();
        final List<Voice> voices = new ArrayList<>();

        for (Voice voice : measure.getVoices()) {
            if (voice.isMeasureRest()) {
                continue;
            }

            final List<AbstractChordInter> chords = voice.getChords();

            if (chords.isEmpty() || (chords.get(0).getTimeOffset() == null)) {
                return false;
            }

            voices.add(voice);
        }

        while (!voices.isEmpty()) {
            // Next voice: one starting the measure, or on a slot already timed
            Voice voice = voices.get(0);
            Rational start = voice.getChords().get(0).getTimeOffset();

            for (Voice v : voices) {
                final AbstractChordInter first = v.getChords().get(0);
                final Rational known = startInSlot(first, starts);

                if ((known != null) || first.getTimeOffset().equals(Rational.ZERO)) {
                    voice = v;
                    start = (known != null) ? known : Rational.ZERO;
                    break;
                }
            }

            voices.remove(voice);

            final List<AbstractChordInter> chords = voice.getChords();
            Rational end = start;
            boolean holds = false;

            for (AbstractChordInter chord : chords) {
                final boolean dropped = tuplets.contains(chord.getTuplet());
                final Rational dur = dropped ? chord.getDurationSansTuplet() : chord.getDuration();

                if (dur == null) {
                    return false;
                }

                holds |= dropped;
                starts.put(chord, end);
                end = end.plus(dur);
            }

            if ((end.compareTo(expected) > 0) || (onBar && holds && !end.equals(expected))) {
                return false;
            }

            if ((longest == null) || (end.compareTo(longest) > 0)) {
                longest = end;
            }
        }

        final List<AbstractChordInter> timed = new ArrayList<>(starts.keySet());

        for (int i = 0; i < timed.size(); i++) {
            final AbstractChordInter one = timed.get(i);

            for (AbstractChordInter two : timed.subList(i + 1, timed.size())) {
                if ((one.getVoice() != two.getVoice()) && areAligned(one, two) && !starts.get(one)
                        .equals(starts.get(two))) {
                    return false;
                }
            }
        }

        return expected.equals(longest);
    }

    //------------//
    // areAligned //
    //------------//
    /**
     * Whether two chords are printed one above the other: a note of one overlaps a note of
     * the other in abscissa by half its width at least.
     */
    private static boolean areAligned (AbstractChordInter one,
                                       AbstractChordInter two)
    {
        for (Inter n1 : one.getNotes()) {
            final Rectangle b1 = n1.getBounds();

            for (Inter n2 : two.getNotes()) {
                final Rectangle b2 = n2.getBounds();
                final int overlap = Math.min(b1.x + b1.width, b2.x + b2.width) - Math.max(
                        b1.x,
                        b2.x);

                if (2 * overlap >= Math.min(b1.width, b2.width)) {
                    return true;
                }
            }
        }

        return false;
    }

    //-------------//
    // startInSlot //
    //-------------//
    /**
     * The start already found for a chord printed above or below a chord, or else for another
     * chord of its slot, if any.
     */
    private static Rational startInSlot (AbstractChordInter chord,
                                         Map<AbstractChordInter, Rational> starts)
    {
        for (Entry<AbstractChordInter, Rational> entry : starts.entrySet()) {
            if (areAligned(chord, entry.getKey())) {
                return entry.getValue();
            }
        }

        final Slot slot = chord.getSlot();

        if (slot != null) {
            for (AbstractChordInter other : slot.getChords()) {
                final Rational start = starts.get(other);

                if (start != null) {
                    return start;
                }
            }
        }

        return null;
    }

    //------------//
    // isCompound //
    //------------//
    /**
     * Whether a time is compound: its beat is three of its units, as in 6/8 or 12/8.
     */
    private static boolean isCompound (TimeRational time)
    {
        return (time.num % 3 == 0) && (time.num > 3) && (time.den >= 8);
    }

    //---------//
    // isShort //
    //---------//
    /**
     * Whether every timed voice of a measure ends before its expected duration.
     */
    private static boolean isShort (Measure measure,
                                    Rational expected)
    {
        boolean timed = false;

        for (Voice voice : measure.getVoices()) {
            if (voice.isMeasureRest()) {
                return false;
            }

            final AbstractChordInter last = voice.getLastChord();
            final Rational end = (last != null) ? last.getEndTime() : null;

            if (end == null) {
                return false;
            }

            if (end.compareTo(expected) >= 0) {
                return false;
            }

            timed = true;
        }

        return timed;
    }

    //---------------//
    // isPartlyShort //
    //---------------//
    /**
     * Whether every voice of a measure is timed and ends on or before its expected duration,
     * one of them before.
     */
    private static boolean isPartlyShort (Measure measure,
                                          Rational expected)
    {
        boolean anyShort = false;

        for (Voice voice : measure.getVoices()) {
            if (voice.isMeasureRest()) {
                continue;
            }

            final AbstractChordInter last = voice.getLastChord();
            final Rational end = (last != null) ? last.getEndTime() : null;

            if ((end == null) || (end.compareTo(expected) > 0)) {
                return false;
            }

            anyShort |= (end.compareTo(expected) < 0);
        }

        return anyShort;
    }

    //-------------------------//
    // readStackActualDuration //
    //-------------------------//
    /**
     * Retrieve stack actual duration.
     */
    private void readStackActualDuration ()
    {
        try {
            // Determine stack actual duration
            final Rational actualDuration;

            if (stack.getVoices().isEmpty()) {
                actualDuration = Rational.ZERO; // No voice, hence no duration
            } else {
                Rational slotsDur = stack.getSlotsDuration();

                if (!slotsDur.equals(Rational.ZERO)) {
                    actualDuration = slotsDur; // Slots found, use slots-based duration
                } else {
                    actualDuration = stack.getExpectedDuration(); // No slot, just whole/multi rests
                }
            }

            stack.setActualDuration(actualDuration);
        } catch (Exception ex) {
            logger.warn("StackRhythm. Error visiting " + stack + " " + ex, ex);
        }
    }
}
