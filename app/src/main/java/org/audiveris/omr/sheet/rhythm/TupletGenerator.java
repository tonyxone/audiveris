//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                  T u p l e t G e n e r a t o r                                 //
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
import org.audiveris.omr.math.GeoUtil;
import org.audiveris.omr.math.Rational;
import static org.audiveris.omr.math.Rational.ONE_OVER_FOUR;
import static org.audiveris.omr.math.Rational.THREE_OVER_TWO;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AbstractChordInter;
import org.audiveris.omr.sig.inter.AbstractTimeInter;
import org.audiveris.omr.sig.inter.BeamGroupInter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.inter.TupletInter;
import org.audiveris.omr.sig.relation.ChordTupletRelation;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.ui.symbol.FontSymbol;
import org.audiveris.omr.ui.symbol.MusicFamily;
import org.audiveris.omr.util.Entities;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Class <code>TupletGenerator</code> checks each voice of a measure for suitable implicit
 * tuplet signs.
 * <p>
 * We have to choose the type (3 or 6) for all inserted tuplet instances and their locations.
 * <ol>
 * <li>Find the number of beats in the measure,
 * <li>Group chords on these beats,
 * <li>Assign one implicit tuplet per beat.
 * </ol>
 * BEWARE:
 * Moonlight sonata has a cut common signature (2/2), for which a beat value is 1/2, but
 * the notes in a measure are grouped as in a 4/4 signature (4 triplets) rather than 2 sixlets.
 * <p>
 * So, using the beat unit does not always work.
 * We thus look at beam groups as well when processing a voice with x/2 signature
 *
 * @author Hervé Bitteur
 */
public class TupletGenerator
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Logger logger = LoggerFactory.getLogger(TupletGenerator.class);

    //~ Instance fields ----------------------------------------------------------------------------

    /** Underlying measure. */
    private final Measure measure;

    private final SystemInfo system;

    private final Scale scale;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Create a <code>TupletGenerator</code> object.
     *
     * @param measure the underlying measure
     */
    public TupletGenerator (Measure measure)
    {
        this.measure = measure;

        system = measure.getPart().getSystem();
        scale = system.getSheet().getScale();
    }

    //~ Methods ------------------------------------------------------------------------------------

    //-------------//
    // buildGroups //
    //-------------//
    /**
     * Gather the chords of the provided voice into chord groups (likely to be linked
     * to a tuplet sign).
     *
     * @param voice    the provided voice
     * @param duration the normal duration of a chord group (generally one beat)
     * @return the sequence of chord groups
     */
    private List<List<AbstractChordInter>> buildGroups (Voice voice,
                                                        Rational duration)
    {
        // Raw duration (ignoring implicit tuplet signs)
        final Rational rawDuration = duration.times(THREE_OVER_TWO);

        final List<List<AbstractChordInter>> groups = new ArrayList<>();

        // Groups start with the voice, which may start after the measure start
        final Rational start = voice.getChords().get(0).getTimeOffset();
        Rational nextTime = (start != null) ? start : Rational.ZERO;
        List<AbstractChordInter> currentGroup = null;

        for (AbstractChordInter ch : voice.getChords()) {
            final Rational time = ch.getTimeOffset();

            // A chord with no time offset yet just stays in the current group
            if ((time != null) && (time.compareTo(nextTime) >= 0)) {
                nextTime = nextTime.plus(rawDuration);
                groups.add(currentGroup = new ArrayList<>());
            }

            if (currentGroup != null) {
                currentGroup.add(ch);
            }
        }

        return groups;
    }

    //-------------//
    // checkGroups //
    //-------------//
    /**
     * Check there is at most one beam group per chord group.
     *
     * @param groups the sequence of chord groups
     * @return the starting chord of the first different group found, or null
     */
    private AbstractChordInter checkGroups (List<List<AbstractChordInter>> groups)
    {
        for (List<AbstractChordInter> group : groups) {
            BeamGroupInter beamGroup = null;

            for (AbstractChordInter ch : group) {
                final BeamGroupInter bg = ch.getBeamGroup();

                if (bg != null) {
                    if (beamGroup == null) {
                        beamGroup = bg;
                    } else if (beamGroup != bg) {
                        return ch;
                    }
                }
            }
        }

        return null; // No different beam group found
    }

    //------------//
    // dumpVoices //
    //------------//
    /**
     * Dump measure voices, except the whole rest voices.
     */
    private void dumpVoices ()
    {
        logger.info("{}", measure);

        final List<Voice> voices = new ArrayList<>(measure.getVoices());
        Collections.sort(voices, Voices.byId);

        for (Voice voice : voices) {
            Rational end = null;

            for (AbstractChordInter ch : voice.getChords()) {
                final Rational chDur = ch.getDuration();
                end = (end == null) ? chDur : end.plus(chDur);
            }

            logger.info("   {} duration:{}", voice, end);
        }
    }

    //---------------------//
    // findImplicitTuplets //
    //---------------------//
    /**
     * Inspect all measure voices for those that start in first slot and exhibit a
     * duration (without any implicit tuplet) which is exactly 3/2 times the measure
     * expected duration.
     * <p>
     * NOTA: this works only if ALL chords in voice should get a tuplet!
     * <p>
     * Then force tuplet injection to each such voice
     *
     * @return the collection of tuplet signs created, perhaps empty
     */
    public List<TupletInter> findImplicitTuplets ()
    {
        final Rational expected = measure.getStack().getExpectedDuration();
        List<TupletInter> created = null;

        for (Voice voice : measure.getVoices()) {
            if (voice.isMeasureRest()) {
                continue;
            }

            final List<AbstractChordInter> chords = voice.getChords();
            final Rational start = chords.get(0).getTimeOffset();

            if (start == null) {
                continue;
            }

            if (!Rational.ZERO.equals(start)) {
                if (isLateTripletVoice(voice, start, expected)) {
                    if (created == null) {
                        created = new ArrayList<>();
                    }

                    created.addAll(forceTuplets(voice));
                    logger.debug("{} {} rechecked with implicit tuplets from {}", measure, voice, start);
                }

                continue;
            }

            // Compute total voice duration, ignoring tuplets if any
            // So, we cannot simply use last chord end time
            final Rational stop = voice.getDurationSansTuplet();
            final Rational ratio = stop.divides(expected);

            if (ratio.equals(THREE_OVER_TWO)) {
                if (created == null) {
                    created = new ArrayList<>();
                }

                created.addAll(forceTuplets(voice));
                logger.debug("{} {} rechecked with implicit tuplets", measure, voice);
            } else {
                final List<TupletInter> partial = findPartialTuplets(voice, expected);

                if (!partial.isEmpty()) {
                    if (created == null) {
                        created = new ArrayList<>();
                    }

                    created.addAll(partial);
                    logger.debug("{} {} rechecked with partial implicit tuplets", measure, voice);
                }
            }
        }

        if (created == null) {
            return Collections.emptyList();
        }

        return created;
    }

    //--------------------//
    // findPartialTuplets //
    //--------------------//
    /**
     * Inspect a voice in which only some chord groups would be tuplets.
     * <p>
     * A typical case is a voice mixing (unmarked) triplet eighths with plain quarters.
     * Candidates are the beam groups of 3 (or 6) chords of equal duration, not already in a
     * tuplet, and the "free" triples: 3 consecutive non-beamed chords (rests or flagged notes)
     * of equal duration, starting on a beat (for example a triplet whose sign was missed).
     * <p>
     * If shrinking a set of candidates by 2/3 removes exactly the voice excess beyond the measure
     * expected duration, an implicit tuplet is generated for each of them.
     * Beam groups alone are tried first, then beam groups and free triples, then free triples.
     *
     * @param voice    the voice to inspect
     * @param expected the measure expected duration
     * @return the collection of tuplet signs created, perhaps empty
     */
    private List<TupletInter> findPartialTuplets (Voice voice,
                                                  Rational expected)
    {
        final List<AbstractChordInter> chords = voice.getChords();
        final AbstractChordInter first = chords.get(0);

        if (first.getTimeOffset() == null) {
            return Collections.emptyList();
        }

        // Voice end, ignoring implicit tuplets (which are about to be removed)
        Rational end = first.getTimeOffset();
        final List<List<AbstractChordInter>> beamGroups = new ArrayList<>();
        final List<List<AbstractChordInter>> freeTriples = new ArrayList<>();
        final List<BeamGroupInter> seenGroups = new ArrayList<>();
        final List<AbstractChordInter> run = new ArrayList<>();
        Rational runDur = null;

        for (AbstractChordInter ch : chords) {
            final TupletInter tuplet = ch.getTuplet();
            final boolean explicit = ((tuplet != null) && !tuplet.isImplicit())
                    || ch.isTremoloHalf();
            final Rational dur = explicit ? ch.getDuration() : ch.getDurationSansTuplet();

            if (dur == null) {
                return Collections.emptyList();
            }

            final BeamGroupInter bg = ch.getBeamGroup();

            if (bg != null) {
                if (!seenGroups.contains(bg)) {
                    seenGroups.add(bg);

                    if (isTupletCandidate(bg, voice)) {
                        final List<AbstractChordInter> group = new ArrayList<>(bg.getChords());
                        Collections.sort(group, Inters.byCenterAbscissa);
                        beamGroups.add(group);
                    } else {
                        final List<AbstractChordInter> part = tripletPart(bg, voice);

                        if (part != null) {
                            beamGroups.add(part);
                        }
                    }
                }

                run.clear();
            } else if (explicit) {
                run.clear();
            } else {
                // Free triple, starting on a beat (a multiple of twice the chord duration)
                if (!run.isEmpty() && !dur.equals(runDur)) {
                    run.clear();
                }

                if (run.isEmpty()) {
                    if (end.divides(dur.times(2)).den == 1) {
                        run.add(ch);
                        runDur = dur;
                    }
                } else {
                    run.add(ch);

                    if (run.size() == 3) {
                        freeTriples.add(new ArrayList<>(run));
                        run.clear();
                    }
                }
            }

            end = end.plus(dur);
        }

        final Rational excess = end.minus(expected);

        if (excess.compareTo(Rational.ZERO) <= 0) {
            return Collections.emptyList();
        }

        final List<List<AbstractChordInter>> both = new ArrayList<>(beamGroups);
        both.addAll(freeTriples);

        for (List<List<AbstractChordInter>> set : List.of(beamGroups, both, freeTriples)) {
            if (set.isEmpty()) {
                continue;
            }

            Rational saving = Rational.ZERO;

            for (List<AbstractChordInter> group : set) {
                for (AbstractChordInter c : group) {
                    saving = saving.plus(c.getDurationSansTuplet().divides(3));
                }
            }

            if (excess.equals(saving)) {
                final List<TupletInter> created = new ArrayList<>();

                for (List<AbstractChordInter> group : set) {
                    created.add(generateOneTuplet(group));
                }

                return created;
            }
        }

        return Collections.emptyList();
    }

    //-------------------//
    // isTupletCandidate //
    //-------------------//
    /**
     * Check whether a beam group could be an implicit tuplet: all its chords in the
     * provided voice, 3 or 6 of them, of equal duration and without any tuplet yet.
     *
     * @param bg    the beam group
     * @param voice the containing voice
     * @return true if so
     */
    private boolean isTupletCandidate (BeamGroupInter bg,
                                       Voice voice)
    {
        final List<AbstractChordInter> bgChords = bg.getChords();
        final int size = bgChords.size();

        if ((size != 3) && (size != 6)) {
            return false;
        }

        Rational dur = null;

        for (AbstractChordInter c : bgChords) {
            if ((c.getVoice() != voice) || (c.getTuplet() != null && !c.getTuplet().isImplicit())) {
                return false;
            }

            final Rational d = c.getDurationSansTuplet();

            if ((d == null) || ((dur != null) && !dur.equals(d))) {
                return false;
            }

            dur = d;
        }

        return true;
    }

    //-------------//
    // tripletPart //
    //-------------//
    /**
     * The 3 or 6 chords of equal value that start or end a larger beam group of the provided
     * voice, such as the three 16ths after eight 32nds, if any.
     *
     * @param bg    the beam group
     * @param voice the containing voice
     * @return the chords of the run, in abscissa order, or null
     */
    private List<AbstractChordInter> tripletPart (BeamGroupInter bg,
                                                  Voice voice)
    {
        final List<AbstractChordInter> group = new ArrayList<>(bg.getChords());

        if ((group.size() <= 3) || isTripletTotal(group)) {
            return null;
        }

        Collections.sort(group, Inters.byCenterAbscissa);

        final List<AbstractChordInter> run = tripletRun(group);

        if ((run == null) || (run.size() == group.size())) {
            return null;
        }

        for (AbstractChordInter c : run) {
            if ((c.getVoice() != voice) || (c.getTuplet() != null && !c.getTuplet().isImplicit())) {
                return null;
            }
        }

        final List<AbstractChordInter> part = new ArrayList<>(run);
        Collections.sort(part, Inters.byCenterAbscissa);

        return part;
    }

    //--------------//
    // getBeatValue //
    //--------------//
    /**
     * The beat value of the time signature if available, otherwise a quarter.
     *
     * @return the beat value
     */
    private Rational getBeatValue ()
    {
        final AbstractTimeInter timeSig = measure.getStack().getCurrentTimeSignature();

        return (timeSig != null) ? timeSig.getBeatValue() : ONE_OVER_FOUR;
    }

    //--------------------//
    // isLateTripletVoice //
    //--------------------//
    /**
     * Check whether a voice starting after the measure start is a run of triplets to the
     * measure end.
     * <p>
     * A triplet group beamed across staves, as in bar 26 of Debussy's first Arabesque, starts a
     * voice that goes on with a tied note on its own staff, while the run of triplets that
     * follows the group on the other staff starts a voice of its own after the measure start.
     * Read without tuplets, such a run starts on a beat of triplets (one beat and a half of
     * plain values) and ends one half beyond the measure end, as a whole voice of triplets.
     *
     * @param voice    the voice to check
     * @param start    the voice start, read without implicit tuplets
     * @param expected the measure expected duration
     * @return true if the voice should be read as triplets
     */
    private boolean isLateTripletVoice (Voice voice,
                                        Rational start,
                                        Rational expected)
    {
        final Rational rawBeat = getBeatValue().times(THREE_OVER_TWO);

        if (start.divides(rawBeat).den != 1) {
            return false;
        }

        final Rational stop = start.plus(voice.getDurationSansTuplet());

        return stop.divides(expected).equals(THREE_OVER_TWO);
    }

    //--------------//
    // forceTuplets //
    //--------------//
    /**
     * Inject implicit tuplet(s) for the provided voice.
     *
     * @param voice the voice to be processed
     * @return the collection of created tuplet signs
     */
    private List<TupletInter> forceTuplets (Voice voice)
    {
        final Rational duration = getBeatValue();

        // Group chords by duration
        List<List<AbstractChordInter>> groups = buildGroups(voice, duration);

        // Check beam grouping in voice, is it consistent with beat value?
        // At least we can do this for beat value of 1/2
        if ((checkGroups(groups) != null) && duration.equals(Rational.HALF)) {
            groups = buildGroups(voice, ONE_OVER_FOUR);
        }

        final List<TupletInter> created = new ArrayList<>();

        // Process each beat group
        for (List<AbstractChordInter> group : groups) {
            final List<AbstractChordInter> extGroup = new ArrayList<>();
            created.addAll(generateTuplets(group, extGroup));
        }

        return created;
    }

    //-------------------//
    // generateOneTuplet //
    //-------------------//
    /**
     * Generate one implicit tuplet for the provided group of chords.
     * <p>
     * If the chords are already linked to a tuplet, this existing tuplet is returned.
     * <p>
     * We use the approximate number of notes in the provided beat group to choose between
     * TUPLET_THREE and TUPLET_SIX for tuplet shape.
     * <p>
     * Working assumption: If a chord of a beam group is implied, link the whole beam group,
     * including the interleaved rests.
     *
     * @param group the group of chords
     * @return the generated implicit tuplet
     */
    public TupletInter generateOneTuplet (List<AbstractChordInter> group)
    {
        return generateOneTuplet(group, null);
    }

    //-------------------//
    // generateOneTuplet //
    //-------------------//
    /**
     * Generate one implicit tuplet of the provided shape for the provided group of chords.
     *
     * @param group the group of chords
     * @param shape the tuplet shape, or null to choose it from the group size
     * @return the generated implicit tuplet
     */
    public TupletInter generateOneTuplet (List<AbstractChordInter> group,
                                          Shape shape)
    {
        final SIGraph sig = system.getSig();

        // Existing tuplet?
        for (AbstractChordInter ch : group) {
            for (Relation rel : sig.getRelations(ch, ChordTupletRelation.class)) {
                return (TupletInter) sig.getOppositeInter(ch, rel);
            }
        }

        // Simplistic approach
        if (shape == null) {
            final int nb = (int) Math.rint(group.size() / 3.0);
            shape = (nb == 1) ? Shape.TUPLET_THREE : Shape.TUPLET_SIX;
        }

        final TupletInter tuplet = new TupletInter(null, shape, 1.0);
        tuplet.setImplicit(true);

        // Precise tuplet bounds, above or below group
        tuplet.setBounds(inferTupletBounds(group, shape));

        sig.addVertex(tuplet);
        tuplet.setAbnormal(false);
        measure.addInter(tuplet);

        // Set relation between tuplet and every chord in group
        for (AbstractChordInter ch : group) {
            sig.addEdge(ch, tuplet, new ChordTupletRelation(shape));
        }

        return tuplet;
    }

    //-----------------//
    // generateTuplets //
    //-----------------//
    /**
     * Generate one or several implicit tuplet 's for the provided group of chords.
     * <p>
     * If the provided group of chords contains more than one beam group, it is split in 2.
     *
     * @param group    (input) the original group of chords
     * @param extGroup (output) the extended group of chords
     * @return the generated implicit tuplet(s)
     */
    public List<TupletInter> generateTuplets (List<AbstractChordInter> group,
                                              List<AbstractChordInter> extGroup)
    {
        final List<TupletInter> tuplets = new ArrayList<>();

        // Extend to beam group?
        for (AbstractChordInter chord : group) {
            if (chord.isTremoloHalf()) {
                continue; // A tremolo is no part of a tuplet with other notes
            }

            final BeamGroupInter bg = chord.getBeamGroup();

            if (bg != null) {
                for (AbstractChordInter c : bg.getChords()) {
                    if (!extGroup.contains(c)) {
                        extGroup.add(c);
                    }
                }
            } else {
                extGroup.add(chord);
            }
        }

        if (extGroup.isEmpty()) {
            return tuplets;
        }

        Collections.sort(extGroup, Inters.byCenterAbscissa);

        // Not to a beam group that also holds plain notes before or after a triplet
        if (!isTripletTotal(extGroup)) {
            final List<AbstractChordInter> run = tripletRun(extGroup);

            if (run != null) {
                extGroup.retainAll(run);
            }
        }

        // Check if more than one beam group is present
        final AbstractChordInter pivot = checkGroups(Arrays.asList(extGroup));

        if (pivot != null) {
            final int index = extGroup.indexOf(pivot);
            tuplets.add(generateOneTuplet(extGroup.subList(0, index)));
            tuplets.add(generateOneTuplet(extGroup.subList(index, extGroup.size())));
        } else {
            tuplets.add(generateOneTuplet(extGroup));
        }

        return tuplets;
    }

    //------------//
    // tripletRun //
    //------------//
    /**
     * The 3 or 6 chords of equal value, ignoring tuplets, that start or else end a group
     * of chords, if any.
     *
     * @param chords the chords, in abscissa order
     * @return the run found, or null
     */
    private static List<AbstractChordInter> tripletRun (List<AbstractChordInter> chords)
    {
        for (boolean leading : new boolean[] { true, false }) {
            final List<AbstractChordInter> run = new ArrayList<>(chords);

            if (!leading) {
                Collections.reverse(run);
            }

            final Rational dur = run.get(0).getDurationSansTuplet();
            int count = 0;

            while ((count < run.size()) && (dur != null)
                    && dur.equals(run.get(count).getDurationSansTuplet())) {
                count++;
            }

            if ((count == 3) || (count == 6)) {
                return run.subList(0, count);
            }
        }

        return null;
    }

    //----------------//
    // isTripletTotal //
    //----------------//
    /**
     * Tell whether the chords, ignoring tuplets, last three times a note value in all,
     * as the chords of a triplet do.
     *
     * @param chords the chords
     * @return true if so
     */
    private static boolean isTripletTotal (List<AbstractChordInter> chords)
    {
        if (chords.isEmpty()) {
            return false;
        }

        Rational total = Rational.ZERO;

        for (AbstractChordInter chord : chords) {
            final Rational dur = chord.getDurationSansTuplet();

            if (dur == null) {
                return false;
            }

            total = total.plus(dur);
        }

        return (total.num == 3) && (Integer.bitCount(total.den) == 1);
    }

    //-------------------//
    // inferTupletBounds //
    //-------------------//
    /**
     * Determine acceptable location and dimension for an implicit tuplet that would
     * apply to the provided group of chords.
     *
     * @param group the provided group of chords
     * @param shape the tuplet shape
     * @return the precise tuplet bounds
     */
    private Rectangle inferTupletBounds (List<AbstractChordInter> group,
                                         Shape shape)
    {
        // Tuplet dimension
        final MusicFamily family = system.getSheet().getStub().getMusicFamily();
        final FontSymbol own = shape.getFontSymbolByInterline(family, scale.getInterline());
        final FontSymbol fs = (own != null) ? own
                : Shape.TUPLET_THREE.getFontSymbolByInterline(family, scale.getInterline());
        final Dimension dim = fs.getDimension();

        // Vertical direction from group to tuplet, based on group tails side
        final TreeMap<Integer, List<AbstractChordInter>> dirs = new TreeMap<>();

        for (AbstractChordInter ch : group) {
            final int dir = ch.getStemDir();

            if (dir != 0) {
                List<AbstractChordInter> chords = dirs.get(dir);

                if (chords == null) {
                    dirs.put(dir, chords = new ArrayList<>());
                }

                chords.add(ch);
            }
        }

        int dir = 0;
        int bestCount = 0;

        for (Map.Entry<Integer, List<AbstractChordInter>> entry : dirs.entrySet()) {
            final int count = entry.getValue().size();

            if ((dir == 0) || (bestCount < count)) {
                dir = entry.getKey();
                bestCount = count;
            }
        }

        if (dir == 0) {
            dir = -1; // Safer
        }

        // Tuplet bounds
        final Rectangle box = Entities.getBounds(group);
        final Point center = GeoUtil.center(box);
        final int margin = dim.height / 10; // Small vertical margin between chord tail and tuplet
        final Rectangle tupletBox = new Rectangle(
                center.x - (dim.width / 2),
                center.y + (dir * ((box.height / 2) + margin + ((dir < 0) ? dim.height : 0))),
                dim.width,
                dim.height);

        return tupletBox;
    }
}
