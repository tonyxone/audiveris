//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                   T u p l e t s B u i l d e r                                  //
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
import org.audiveris.omr.math.GeoUtil;
import org.audiveris.omr.math.Rational;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.vector.VectorChecker;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AbstractBeamInter;
import org.audiveris.omr.sig.inter.AbstractChordInter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.inter.StemInter;
import org.audiveris.omr.sig.inter.TupletInter;
import org.audiveris.omr.sig.relation.ChordTupletRelation;
import org.audiveris.omr.sig.relation.Link;
import org.audiveris.omr.sig.relation.Relation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * Class <code>TupletsBuilder</code> tries to connect every tuplet symbol in a measure stack
 * to its embraced chords.
 *
 * @author Hervé Bitteur
 */
public class TupletsBuilder
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(TupletsBuilder.class);

    //~ Instance fields ----------------------------------------------------------------------------

    /** The dedicated measure stack. */
    private final MeasureStack stack;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new <code>TupletsBuilder</code> object.
     *
     * @param stack the dedicated stack
     */
    public TupletsBuilder (MeasureStack stack)
    {
        this.stack = stack;
    }

    //~ Methods ------------------------------------------------------------------------------------

    //-----------------//
    // getChordsAround //
    //-----------------//
    /**
     * Report the list of AbstractChordInter instances (rests & heads) in the
     * neighborhood of the specified Inter.
     * <p>
     * Neighborhood is limited horizontally by the measure sides and vertically by the staves above
     * and below.
     *
     * @param tuplet the inter of interest
     * @return the list of neighbors, sorted by euclidean distance to tuplet sign
     */
    private List<AbstractChordInter> getChordsAround (TupletInter tuplet)
    {
        final List<AbstractChordInter> chords = new ArrayList<>();
        final Point tupletCenter = tuplet.getCenter();

        if (stack == null) {
            return chords;
        }

        final List<Staff> stavesAround = stack.getSystem().getStavesAround(tupletCenter);
        logger.trace("{} around:{}", tuplet, stavesAround);

        for (AbstractChordInter chord : stack.getStandardChords()) {
            final List<Staff> chordStaves = new ArrayList<>(chord.getStaves());
            chordStaves.retainAll(stavesAround);

            if (!chordStaves.isEmpty()) {
                chords.add(chord);
            }
        }

        Collections.sort(chords, new ByEuclidean(tupletCenter));
        logger.trace("Chords: {}", Inters.ids(chords));

        return chords;
    }

    //------------------//
    // linkStackTuplets //
    //------------------//
    /**
     * Try to link all tuplet signs in stack.
     * <p>
     * A tuplet sign embraces a specific number of notes (heads / rests).
     * <p>
     * Its neighborhood is limited in its part, vertically to staff above and staff below and
     * horizontally to its containing measure stack.
     */
    public void linkStackTuplets ()
    {
        final Set<TupletInter> tuplets = stack.getTuplets();
        final List<TupletInter> orphans = new ArrayList<>();

        for (TupletInter tuplet : tuplets) {
            if (tuplet.isVip()) {
                logger.info("VIP linkStackTuplets for {}", tuplet);
            }

            // Purge existing tuplet-chord relations, except manual ones if any
            final SIGraph sig = stack.getSystem().getSig();
            final Set<Relation> rels = sig.getRelations(tuplet, ChordTupletRelation.class);

            for (Relation rel : rels) {
                if (!rel.isManual()) {
                    sig.removeEdge(rel);
                }
            }

            final Collection<Link> links = lookupLinks(tuplet);

            for (Link link : links) {
                link.applyTo(tuplet);
            }

            if (!tuplet.isManual() && !sig.hasRelation(tuplet, ChordTupletRelation.class)) {
                if (VectorChecker.isDrawnTuplet(tuplet)) {
                    orphans.add(tuplet);
                } else {
                    tuplet.remove();
                }
            }
        }

        // The signs drawn by the PDF are real ones: once all others have their chords, look for
        // the remaining chords they are centered on
        for (TupletInter tuplet : orphans) {
            final List<AbstractChordInter> chords = getCenteredChords(tuplet);

            if (chords.isEmpty()) {
                tuplet.remove();
            } else {
                for (AbstractChordInter chord : chords) {
                    new Link(chord, new ChordTupletRelation(tuplet.getShape()), false).applyTo(
                            tuplet);
                }
            }
        }

        for (TupletInter tuplet : stack.getTuplets()) {
            if (!tuplet.isManual() && VectorChecker.isDrawnTuplet(tuplet)) {
                keepWholeBeamGroup(tuplet);
            }
        }

        dropWideSigns();
        separateSharedChords();
    }

    //--------------------//
    // keepWholeBeamGroup //
    //--------------------//
    /**
     * When the chords of a tuplet sign leave out some chords of their beam group, link the sign to
     * the chords it is centered on, if they leave none.
     * <p>
     * An eighth and a sixteenth rest make a small tuplet by themselves, within a beam group of two
     * eighths, this rest and a sixteenth (Chopin's Etude op. 10 no. 12, bar 52).
     *
     * @param tuplet the sign, drawn by the PDF
     */
    private void keepWholeBeamGroup (TupletInter tuplet)
    {
        final List<AbstractChordInter> old = new ArrayList<>(tuplet.getChords());

        if (old.isEmpty() || !cutsBeamGroup(old, lineOf(old.get(0)))) {
            return;
        }

        final SIGraph sig = stack.getSystem().getSig();
        sig.getRelations(tuplet, ChordTupletRelation.class).forEach(sig::removeEdge);

        final List<AbstractChordInter> centered = getCenteredChords(tuplet);
        final boolean better = !centered.isEmpty() && centered.containsAll(old) && !cutsBeamGroup(
                centered,
                lineOf(centered.get(0)));

        for (AbstractChordInter chord : better ? centered : old) {
            new Link(chord, new ChordTupletRelation(tuplet.getShape()), false).applyTo(tuplet);
        }
    }

    /**
     * Report all the chords of the stack in the staff of the provided chord.
     */
    private List<AbstractChordInter> lineOf (AbstractChordInter chord)
    {
        final List<AbstractChordInter> line = new ArrayList<>(stack.getStandardChords());
        line.removeIf(c -> c.getTopStaff() != chord.getTopStaff());

        return line;
    }

    //-------------------//
    // getCenteredChords //
    //-------------------//
    /**
     * Report the consecutive chords of one staff a tuplet sign is centered on, and which together
     * last for a tuplet.
     * <p>
     * When the sign is on the beam side, all the chords of the beam are collected at once: two
     * triplets under the same beam made too many chords for each sign (Beethoven's sonata op. 111,
     * page 11). And a bracket may embrace chords of different durations, the closest ones not being
     * the right ones.
     *
     * @param tuplet the tuplet sign
     * @return the chords, from left to right, or an empty list
     */
    private List<AbstractChordInter> getCenteredChords (TupletInter tuplet)
    {
        final List<AbstractChordInter> around = getChordsAround(tuplet);
        final int maxShift = stack.getSystem().getSheet().getScale().toPixels(
                constants.maxOrphanShift);
        final Set<Staff> staves = new LinkedHashSet<>();
        around.forEach(chord -> staves.add(chord.getTopStaff()));

        List<AbstractChordInter> best = List.of();
        boolean bestCuts = true;
        double bestShift = Double.MAX_VALUE;

        // The staves come by increasing distance
        for (Staff staff : staves) {
            final List<AbstractChordInter> line = new ArrayList<>(around);
            line.removeIf(chord -> chord.getTopStaff() != staff);
            filterChordsOnAbscissa(tuplet, line);
            line.sort(Comparator.comparingInt(chord -> chord.getCenter().x));

            for (int first = 0; first < line.size(); first++) {
                Rational total = Rational.ZERO;

                for (int last = first; last < line.size(); last++) {
                    final AbstractChordInter chord = line.get(last);
                    final Rational duration = chord.getDurationSansTuplet();

                    if ((duration == null) || (chord.getTuplet() != null)) {
                        break; // Beyond a chord which cannot belong to the tuplet
                    }

                    total = total.plus(duration);

                    if ((last == first) || !isTupletDuration(total, tuplet.getShape())) {
                        continue;
                    }

                    final List<AbstractChordInter> chords = line.subList(first, last + 1);
                    final double shift = orphanShift(tuplet, chords);

                    if (shift > maxShift) {
                        continue;
                    }

                    // Chords that leave no beam group half embraced are preferred
                    final boolean cuts = cutsBeamGroup(chords, line);

                    if ((bestCuts && !cuts) || ((bestCuts == cuts) && (shift < bestShift))) {
                        best = new ArrayList<>(chords);
                        bestCuts = cuts;
                        bestShift = shift;
                    }
                }
            }

            if (!best.isEmpty()) {
                break;
            }
        }

        logger.debug("{} centered on {}", tuplet, best);

        return best;
    }

    //-------------//
    // isDrawnOver //
    //-------------//
    /**
     * Tell whether a tuplet sign is drawn by the PDF and its chords together last for a tuplet.
     *
     * @param tuplet the tuplet sign
     * @param chords the chords linked to the sign
     * @return true if so
     */
    public static boolean isDrawnOver (TupletInter tuplet,
                                       List<AbstractChordInter> chords)
    {
        if ((chords.size() < 2) || !VectorChecker.isDrawnTuplet(tuplet)) {
            return false;
        }

        Rational total = Rational.ZERO;

        for (AbstractChordInter chord : chords) {
            final Rational duration = chord.getDurationSansTuplet();

            if (duration == null) {
                return false;
            }

            total = total.plus(duration);
        }

        return isTupletDuration(total, tuplet.getShape());
    }

    //------------------//
    // isTupletDuration //
    //------------------//
    /**
     * Report whether the provided duration is the one of 3 (or 6) chords of a standard duration.
     *
     * @param total the total duration, without tuplet
     * @param shape the tuplet shape
     * @return true if so
     */
    private static boolean isTupletDuration (Rational total,
                                             Shape shape)
    {
        final Rational base = total.divides(new Rational(expectedCount(shape), 1));

        return (base.num == 1) && (Integer.bitCount(base.den) == 1);
    }

    //-------------//
    // orphanShift //
    //-------------//
    /**
     * Report the horizontal distance from a tuplet sign to the middle of chords, be it the middle
     * of their bounds or of their stems.
     *
     * @param tuplet the tuplet sign
     * @param chords the chords, from left to right
     * @return the distance, in pixels
     */
    private static double orphanShift (TupletInter tuplet,
                                       List<AbstractChordInter> chords)
    {
        final int x = tuplet.getCenter().x;
        final AbstractChordInter first = chords.get(0);
        final AbstractChordInter last = chords.get(chords.size() - 1);
        final Rectangle left = first.getBounds();
        final Rectangle right = last.getBounds();
        final double onBounds = Math.abs(x - ((left.x + right.x + right.width) / 2.0));

        if ((first.getStem() == null) || (last.getStem() == null)) {
            return onBounds;
        }

        return Math.min(
                onBounds,
                Math.abs(
                        x - ((first.getTailLocation().x + last.getTailLocation().x) / 2.0)));
    }

    //---------------//
    // cutsBeamGroup //
    //---------------//
    /**
     * Report whether some chords of a beam group are embraced while others are not.
     *
     * @param chords the embraced chords
     * @param line   all the chords of the staff
     * @return true if so
     */
    private static boolean cutsBeamGroup (List<AbstractChordInter> chords,
                                          List<AbstractChordInter> line)
    {
        final Set<Object> inside = beamGroups(chords);
        final List<AbstractChordInter> others = new ArrayList<>(line);
        others.removeAll(chords);

        return beamGroups(others).stream().anyMatch(inside::contains);
    }

    private static Set<Object> beamGroups (List<AbstractChordInter> chords)
    {
        final Set<Object> groups = new LinkedHashSet<>();

        for (AbstractChordInter chord : chords) {
            if (!chord.isRest() && !chord.getBeams().isEmpty()) {
                groups.add(chord.getBeams().get(0).getGroup());
            }
        }

        return groups;
    }

    //---------------//
    // dropWideSigns //
    //---------------//
    /**
     * When a linked tuplet sign overlaps another linked one much narrower, as a sign whose glyph
     * took in pieces of the bracket next to one made of the digit alone, the wide one goes:
     * its center lies off the digit, and it embraces the last chord of the previous tuplet
     * (Hisaishi's Bygone Days, bar 17).
     */
    private void dropWideSigns ()
    {
        final List<TupletInter> tuplets = new ArrayList<>(stack.getTuplets());

        for (TupletInter wide : tuplets) {
            if (wide.isRemoved() || wide.isManual()) {
                continue;
            }

            final Rectangle box = wide.getBounds();

            for (TupletInter narrow : tuplets) {
                if ((narrow != wide) && !narrow.isRemoved() && narrow.getBounds().intersects(box)
                        && (box.width > (constants.maxWidthRatio.getValue() * narrow.getBounds()
                                .width))) {
                    logger.debug("{} wider than {}", wide, narrow);
                    wide.remove();

                    break;
                }
            }
        }
    }

    //----------------------//
    // separateSharedChords //
    //----------------------//
    /**
     * When two tuplet signs embrace exactly the same chords, as both hands playing triplets together
     * can make them do, have the sign further from these chords look for other chords, or
     * else the other sign.
     */
    private void separateSharedChords ()
    {
        final List<TupletInter> tuplets = new ArrayList<>(stack.getTuplets());

        for (TupletInter one : tuplets) {
            for (TupletInter two : tuplets) {
                if ((one.getId() >= two.getId()) || !one.getChords().equals(two.getChords())) {
                    continue;
                }

                final boolean oneIsFar = distanceToChords(one, one.getChords()) > distanceToChords(
                        two,
                        two.getChords());

                if (!moveAway(oneIsFar ? one : two, tuplets)) {
                    moveAway(oneIsFar ? two : one, tuplets);
                }
            }
        }
    }

    //----------//
    // moveAway //
    //----------//
    /**
     * Link a tuplet sign to consecutive chords it is centered on, that no other sign embraces
     * and that are neither much further from it nor much wider than its current chords.
     *
     * @param tuplet  the sign to move
     * @param tuplets all the signs of the stack
     * @return true if it moved
     */
    private boolean moveAway (TupletInter tuplet,
                              List<TupletInter> tuplets)
    {
        if (tuplet.isManual()) {
            return false;
        }

        final List<AbstractChordInter> around = getChordsAround(tuplet);
        final List<AbstractChordInter> candidates = new ArrayList<>(around);

        for (TupletInter other : tuplets) {
            if (other != tuplet) {
                candidates.removeAll(other.getChords());
            }
        }

        final SortedSet<AbstractChordInter> chords = getEmbracedChords(tuplet, candidates);

        if ((chords == null) || !isCentered(tuplet, chords) || !isConsecutive(chords, around)
                || !isOneGroup(chords) || (distanceToChords(tuplet, chords) > (distanceToChords(
                        tuplet,
                        tuplet.getChords()) + (2 * stack.getSystem().getSheet().getInterline())))
                || (span(chords) > (1.5 * span(tuplet.getChords())))) {
            return false;
        }

        final SIGraph sig = stack.getSystem().getSig();

        for (Relation rel : sig.getRelations(tuplet, ChordTupletRelation.class)) {
            sig.removeEdge(rel);
        }

        for (AbstractChordInter chord : chords) {
            new Link(chord, new ChordTupletRelation(tuplet.getShape()), false).applyTo(tuplet);
        }

        logger.info("{} moved away from the chords of another sign", tuplet);

        return true;
    }

    //------------//
    // isOneGroup //
    //------------//
    /**
     * Tell whether the head chords all belong to one beam group, or none has a beam.
     */
    private static boolean isOneGroup (SortedSet<AbstractChordInter> chords)
    {
        final Set<Object> groups = new LinkedHashSet<>();
        boolean unbeamed = false;

        for (AbstractChordInter chord : chords) {
            if (!chord.isRest()) {
                if (chord.getBeams().isEmpty()) {
                    unbeamed = true;
                } else {
                    groups.add(chord.getBeams().get(0).getGroup());
                }
            }
        }

        return (groups.size() <= 1) && (groups.isEmpty() || !unbeamed);
    }

    private static int span (Collection<AbstractChordInter> chords)
    {
        int left = Integer.MAX_VALUE;
        int right = Integer.MIN_VALUE;

        for (AbstractChordInter chord : chords) {
            left = Math.min(left, chord.getCenter().x);
            right = Math.max(right, chord.getCenter().x);
        }

        return right - left;
    }

    //------------------//
    // distanceToChords //
    //------------------//
    /**
     * Report the vertical distance from a tuplet sign to the closest of the provided chords.
     */
    private static int distanceToChords (TupletInter tuplet,
                                         Collection<AbstractChordInter> chords)
    {
        final int y = tuplet.getCenter().y;
        int best = Integer.MAX_VALUE;

        for (AbstractChordInter chord : chords) {
            final Rectangle box = chord.getBounds();
            best = Math.min(best, Math.max(0, Math.max(box.y - y, y - (box.y + box.height))));
        }

        return best;
    }

    //-------------//
    // lookupLinks //
    //-------------//
    /**
     * Look up for tuplet relevant chords.
     *
     * @param tuplet the tuplet sign
     * @return the collection of links found, perhaps empty
     */
    public Collection<Link> lookupLinks (TupletInter tuplet)
    {
        // Try to link tuplet with proper chords found in measure stack
        // (just staff above and staff below)
        List<AbstractChordInter> chordcandidates = getChordsAround(tuplet);

        // Now, get the properly embraced chords
        SortedSet<AbstractChordInter> chords = getEmbracedChords(tuplet, chordcandidates);

        if (chords == null) {
            return Collections.emptySet();
        }

        logger.trace("{} connectable to {}", tuplet, chords);

        List<Link> links = new ArrayList<>();

        for (AbstractChordInter chord : chords) {
            links.add(new Link(chord, new ChordTupletRelation(tuplet.getShape()), false));
        }

        return links;
    }

    //~ Static Methods -----------------------------------------------------------------------------

    //---------------//
    // expectedCount //
    //---------------//
    /**
     * Report the number of basic items governed by the tuplet.
     * A given chord may represent several basic items (chords of base duration)
     *
     * @param shape the tuplet shape
     * @return 3 or 6
     */
    private static int expectedCount (Shape shape)
    {
        return switch (shape) {
            case TUPLET_THREE -> 3;
            case TUPLET_SIX -> 6;
            default -> {
                logger.error("Incorrect tuplet shape {}", shape);
                yield 0;
            }
        };
    }

    //------------------------//
    // filterChordsOnAbscissa //
    //------------------------//
    /**
     * If two chords overlap horizontally, discard the one with higher vertical distance
     * from the tuplet sign.
     *
     * @param tuplet     underlying tuplet sign
     * @param candidates the chords candidates, ordered by euclidean distance to sign
     */
    private static void filterChordsOnAbscissa (TupletInter tuplet,
                                                List<AbstractChordInter> candidates)
    {
        final Point pt = tuplet.getCenter();

        // The closest chord gives the value the embraced chords are likely to have
        final Rational value = candidates.isEmpty() ? null : candidates.get(0).getDuration();

        for (int idx1 = 0; idx1 < candidates.size(); idx1++) {
            final AbstractChordInter ch1 = candidates.get(idx1);
            final Rectangle b1 = ch1.getBounds();
            final Point p1 = ch1.getCenter();

            for (int idx2 = idx1 + 1; idx2 < candidates.size(); idx2++) {
                final AbstractChordInter ch2 = candidates.get(idx2);
                final Rectangle b2 = ch2.getBounds();

                if (GeoUtil.xOverlap(b1, b2) > 0) {
                    // Discard ch1 or ch2, based on value then on y-distance
                    final Point p2 = ch2.getCenter();
                    final int byValue = byValue(value, ch1, ch2);
                    final int d1 = (byValue != 0) ? byValue : Math.abs(p1.y - pt.y);
                    final int d2 = (byValue != 0) ? -byValue : Math.abs(p2.y - pt.y);

                    if (d1 < d2) {
                        candidates.remove(ch2);
                        idx2--;
                    } else {
                        candidates.remove(ch1);
                        idx1--;
                        break;
                    }
                }
            }
        }
    }

    //---------//
    // byValue //
    //---------//
    /**
     * Compare two chords that overlap in abscissa by their distance to the value of the
     * chord closest to a tuplet sign.
     * <p>
     * The chords of a tuplet share a value, while a long chord of another voice can stand
     * nearer the sign (Clair de Lune bar 21: the dotted half chord of the bass, whose stem goes
     * down past the sign, took the place of the eighth rest that starts the sextuplet below it).
     *
     * @param value the value of the closest chord, perhaps null
     * @param ch1   a chord
     * @param ch2   another chord
     * @return -1 if ch1 is closer to the value, 1 if ch2 is, 0 if they are as close
     */
    private static int byValue (Rational value,
                                AbstractChordInter ch1,
                                AbstractChordInter ch2)
    {
        final Rational v1 = ch1.getDuration();
        final Rational v2 = ch2.getDuration();

        if ((value == null) || (v1 == null) || (v2 == null) || v1.equals(v2)) {
            return 0;
        }

        if (v1.equals(value)) {
            return -1;
        }

        if (v2.equals(value)) {
            return 1;
        }

        return 0;
    }

    //-------------------//
    // getEmbracedChords //
    //-------------------//
    /**
     * Report the proper collection of chords that are embraced by the tuplet.
     *
     * @param tuplet     underlying tuplet sign
     * @param candidates the chords candidates, ordered by euclidean distance to sign
     * @return the set of embraced chords, ordered from left to right, or null if retrieval failed
     */
    public static SortedSet<AbstractChordInter> getEmbracedChords (TupletInter tuplet,
                                                                   List<AbstractChordInter> candidates)
    {
        logger.trace("{} getEmbracedChords", tuplet);

        // Staves to try, the staff of the closest head-based chord first, as found among the
        // candidates that overlap no closer candidate
        final List<AbstractChordInter> filtered = new ArrayList<>(candidates);
        filterChordsOnAbscissa(tuplet, filtered);

        final List<Staff> staves = new ArrayList<>();
        final Staff targetStaff = getTargetStaff(filtered);

        if (targetStaff != null) {
            staves.add(targetStaff);
        }

        for (AbstractChordInter chord : candidates) {
            final Staff staff = chord.getTopStaff();

            if (!chord.isRest() && !staves.contains(staff)) {
                staves.add(staff);
            }
        }

        // A tuplet sign is centered on the chords it embraces. Besides the closest chords, try
        // the chords closest in abscissa, which a sign far above or below its chords favors,
        // and keep the better centered. When the sign lies between two staves, the closer staff
        // is kept, unless the sign is centered much better on the chords of another one (as a
        // "3" between the staves of Hisaishi's Bygone Days, bar 10, off the middle of the bass
        // chords and right over the middle of the treble triplet it belongs to). These must
        // embrace consecutive chords, and are looked for only for a well recognized sign whose
        // usual choice exists: a sign it cannot link to chords is no tuplet sign, perhaps a
        // fingering.
        final int signX = tuplet.getCenter().x;
        final Comparator<AbstractChordInter> byAbscissa = Comparator.comparingInt(
                chord -> Math.abs(chord.getCenter().x - signX));
        SortedSet<AbstractChordInter> first = null;
        SortedSet<AbstractChordInter> kept = null;

        for (int i = 0; i < staves.size(); i++) {
            final Staff staff = staves.get(i);
            SortedSet<AbstractChordInter> best = null;

            for (boolean onAbscissa : new boolean[] { false, true }) {
                final List<AbstractChordInter> staffCandidates = new ArrayList<>(candidates);

                if ((i > 0) || onAbscissa) {
                    staffCandidates.removeIf(chord -> chord.getTopStaff() != staff);
                }

                if (onAbscissa) {
                    staffCandidates.sort(byAbscissa);
                }

                final SortedSet<AbstractChordInter> chords = embracedOnStaff(
                        tuplet,
                        staffCandidates,
                        staff);

                final boolean usual = (i == 0) && !onAbscissa;

                if (chords == null) {
                    if (usual) {
                        return null;
                    }

                    continue;
                }

                if (first == null) {
                    first = chords;

                    if (tuplet.getGrade() < constants.minAlternativeGrade.getValue()) {
                        return first;
                    }
                }

                if (isCentered(tuplet, chords) && (usual || isConsecutive(chords, candidates))
                        && ((best == null) || (centerShift(tuplet, chords) < centerShift(
                                tuplet,
                                best)))) {
                    best = chords;
                }
            }

            if ((best != null) && ((kept == null) || isMuchBetterCentered(
                    tuplet,
                    best,
                    kept,
                    staff))) {
                kept = best;
            }
        }

        return (kept != null) ? kept : first;
    }

    private static SortedSet<AbstractChordInter> embracedOnStaff (TupletInter tuplet,
                                                                  List<AbstractChordInter> candidates,
                                                                  Staff targetStaff)
    {
        filterChordsOnAbscissa(tuplet, candidates);

        // We consider each candidate in turn, with its duration
        // in order to determine the duration base of the tuplet
        final TupletCollector collector = new TupletCollector(
                tuplet,
                new TreeSet<>(Inters.byFullAbscissa));

        for (AbstractChordInter chord : candidates) {
            // We assume that chords with 2 staves have their tuplet sign above...
            Staff staff = chord.getTopStaff();

            // Check that all chords are on the same staff
            if (staff != targetStaff) {
                continue;
            }

            collector.include(chord);

            // Check we have collected the exact amount of time
            // TODO: Test is questionable for non-reliable candidates
            if (collector.isNotOk()) {
                logger.debug("{} {}", tuplet, collector.getStatusMessage());

                return null;
            } else if (collector.isOk()) {
                if (logger.isDebugEnabled()) {
                    collector.dump();
                }

                return collector.getChords(); // Normal exit
            }
        }

        // Candidates are exhausted, we lack chords
        logger.debug("{} {}", tuplet, collector.getStatusMessage());

        return null;
    }

    //---------------//
    // isConsecutive //
    //---------------//
    /**
     * Tell whether no other chord of the staff lies between the embraced chords.
     *
     * @param chords     the embraced chords, ordered from left to right
     * @param candidates all the chords around the tuplet sign
     * @return true if consecutive
     */
    private static boolean isConsecutive (SortedSet<AbstractChordInter> chords,
                                          List<AbstractChordInter> candidates)
    {
        final Staff staff = chords.first().getTopStaff();
        final int left = chords.first().getCenter().x;
        final int right = chords.last().getCenter().x;

        for (AbstractChordInter chord : candidates) {
            if (chords.contains(chord) || (chord.getTopStaff() != staff)) {
                continue;
            }

            final int x = chord.getCenter().x;

            if ((x > left) && (x < right) && chords.stream().noneMatch(
                    c -> GeoUtil.xOverlap(c.getBounds(), chord.getBounds()) > 0)) {
                return false;
            }
        }

        return true;
    }

    //------------//
    // isCentered //
    //------------//
    /**
     * Tell whether the tuplet sign lies about the middle of the embraced chords.
     *
     * @param tuplet the tuplet sign
     * @param chords the embraced chords, ordered from left to right
     * @return true if centered
     */
    private static boolean isCentered (TupletInter tuplet,
                                       SortedSet<AbstractChordInter> chords)
    {
        final double span = chords.last().getCenter().x - chords.first().getCenter().x;

        return centerShift(tuplet, chords) <= constants.maxCenterShift.getValue() * span;
    }

    //-------------//
    // centerShift //
    //-------------//
    /**
     * Report the horizontal distance from the tuplet sign to the middle of the chords.
     *
     * @param tuplet the tuplet sign
     * @param chords the embraced chords, ordered from left to right
     * @return the distance, in pixels
     */
    private static double centerShift (TupletInter tuplet,
                                       SortedSet<AbstractChordInter> chords)
    {
        final double middle = (chords.first().getCenter().x + chords.last().getCenter().x) / 2;

        return Math.abs(tuplet.getCenter().x - middle);
    }

    //----------------------//
    // isMuchBetterCentered //
    //----------------------//
    /**
     * Tell whether the tuplet sign is centered much better on some chords than on the chords
     * kept so far, and embraces no fewer of them (as Jonny May's Happy Birthday, bar 31, whose
     * "3" under a treble triplet falls right between two bass chords).
     *
     * @param tuplet the tuplet sign
     * @param chords the chords to check
     * @param kept   the chords kept so far
     * @param staff  the staff of the chords to check
     * @return true if no fewer chords are embraced, and if both the ratio and the difference
     *         of shifts are large enough
     */
    private static boolean isMuchBetterCentered (TupletInter tuplet,
                                                 SortedSet<AbstractChordInter> chords,
                                                 SortedSet<AbstractChordInter> kept,
                                                 Staff staff)
    {
        if (chords.size() < kept.size()) {
            return false;
        }

        final double shift = centerShift(tuplet, chords);
        final double keptShift = centerShift(tuplet, kept);
        final double minGap = constants.minBetterShiftGap.getValue()
                * staff.getSpecificInterline();

        return (shift <= constants.maxBetterShiftRatio.getValue() * keptShift)
                && ((keptShift - shift) >= minGap);
    }

    //----------------//
    // getTargetStaff //
    //----------------//
    /**
     * Report the staff of first head-based chord among the sorted candidates
     *
     * @param candidates candidates ordered by distance from tuplet
     * @return the target staff
     */
    private static Staff getTargetStaff (List<AbstractChordInter> candidates)
    {
        for (AbstractChordInter chord : candidates) {
            if (!chord.isRest()) {
                return chord.getTopStaff();
            }
        }

        return null;
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-------------//
    // ByEuclidean //
    //-------------//
    private static class ByEuclidean
            implements Comparator<AbstractChordInter>
    {
        /** The location of the tuplet sign */
        private final Point signPoint;

        ByEuclidean (Point signPoint)
        {
            this.signPoint = signPoint;
        }

        /** Compare their euclidean distance from the signPoint reference */
        @Override
        public int compare (AbstractChordInter c1,
                            AbstractChordInter c2)
        {
            double dx1 = GeoUtil.ptDistanceSq(c1.getBounds(), signPoint.x, signPoint.y);
            double dx2 = GeoUtil.ptDistanceSq(c2.getBounds(), signPoint.x, signPoint.y);

            return Double.compare(dx1, dx2);
        }
    }

    //-----------------//
    // TupletCollector //
    //-----------------//
    private static class TupletCollector
    {
        /** Underlying sign. */
        private final TupletInter tuplet;

        /** The maximum number of base items expected. (TODO: this is not always true) */
        private final int expectedCount;

        /** The chords collected so far. */
        private final SortedSet<AbstractChordInter> chords;

        /** The base duration as identified so far. */
        private Rational base = Rational.MAX_VALUE;

        /** The total duration expected (using the known base). */
        private Rational expectedTotal = Rational.MAX_VALUE;

        /** The total duration so far. */
        private Rational total = Rational.ZERO;

        /** Current status. */
        private Status status;

        TupletCollector (TupletInter tuplet,
                         SortedSet<AbstractChordInter> chords)
        {
            this.tuplet = tuplet;
            expectedCount = expectedCount(tuplet.getShape());
            this.chords = chords;
        }

        /** Include a chord into the collection */
        private void doInclude (AbstractChordInter chord)
        {
            if (chords.add(chord)) {
                Rational sansTuplet = chord.getDurationSansTuplet();
                total = total.plus(sansTuplet);

                // If this is a shorter chord, let's update the base
                // TODO: this is not always true.
                if (sansTuplet.compareTo(base) < 0) {
                    base = sansTuplet;
                    expectedTotal = base.times(expectedCount);
                }
            }
        }

        public void dump ()
        {
            StringBuilder sb = new StringBuilder();

            sb.append(tuplet);

            sb.append(" ").append(status);

            sb.append(" Base:").append(base);

            sb.append(" ExpectedTotal:").append(expectedTotal);

            sb.append(" Total:").append(total);

            for (AbstractChordInter chord : chords) {
                sb.append("\n").append(chord);
            }

            logger.info(sb.toString());
        }

        /**
         * Retrieve all chords linked via the smallest beam to the provided chord.
         * <p>
         * We have to check position of tuplet with respect to chord
         * If tuplet is closer to chord tail side (thus beam) we use siblings
         * Otherwise, tuplet is closer to head and we don't propagate to beam siblings
         *
         * @param chord the provided chord
         * @return all sibling chords, including the chord provided
         */
        protected Set<AbstractChordInter> getBeamSiblings (AbstractChordInter chord)
        {
            final Set<AbstractChordInter> set = new LinkedHashSet<>();
            set.add(chord);

            final StemInter stem = chord.getStem();

            if (stem != null) {
                final Point center = tuplet.getCenter();
                final Point tail = chord.getTailLocation();
                final Point head = chord.getHeadLocation();

                if (center.distanceSq(tail) < center.distanceSq(head)) {
                    // Pick up the smallest beam, if any, connected to this stem
                    int smallestWidth = Integer.MAX_VALUE;
                    AbstractBeamInter smallestBeam = null;

                    for (AbstractBeamInter beam : stem.getBeams()) {
                        int width = beam.getBounds().width;

                        if (width < smallestWidth) {
                            smallestWidth = width;
                            smallestBeam = beam;
                        }
                    }

                    if (smallestBeam != null) {
                        for (StemInter s : smallestBeam.getStems()) {
                            set.addAll(s.getChords());
                        }
                    }
                }
            }

            return set;
        }

        public SortedSet<AbstractChordInter> getChords ()
        {
            return chords;
        }

        public String getStatusMessage ()
        {
            StringBuilder sb = new StringBuilder();
            sb.append(status).append(" sequence in ").append(tuplet.getShape()).append(": ").append(
                    total);

            if (expectedTotal != Rational.MAX_VALUE) {
                sb.append(" vs ").append(expectedTotal);
            }

            return sb.toString();
        }

        public Rational getTotal ()
        {
            return total;
        }

        /** Include the provided chord into the collection */
        public void include (AbstractChordInter chord)
        {
            if (!chords.contains(chord)) {
                // Chord together with its beam-siblings
                // (only if tuplet is on beam side of the stems)
                Set<AbstractChordInter> siblings = getBeamSiblings(chord);

                for (AbstractChordInter ch : siblings) {
                    doInclude(ch);
                }

                // Check count and duration
                // TODO: this is not always true, and thus should be refined!
                if (chords.size() > expectedCount) {
                    status = Status.TOO_MANY;
                } else if (total.compareTo(expectedTotal) > 0) {
                    status = Status.TOO_LONG;
                } else if (total.equals(expectedTotal)) {
                    // Check tuplet sign is within chords abscissae
                    if (isWithinChordsAbscissaRange()) {
                        status = Status.OK;
                    } else {
                        status = Status.OUTSIDE;
                    }
                }
            }
        }

        public boolean isNotOk ()
        {
            return (status != null) && (status != Status.OK);
        }

        public boolean isOk ()
        {
            return status == Status.OK;
        }

        /** Check whether the tuplet sign lies between the chords abscissae. */
        private boolean isWithinChordsAbscissaRange ()
        {
            int signX = tuplet.getCenter().x;

            return (signX >= chords.first().getTailLocation().x) && (signX <= chords.last()
                    .getTailLocation().x);
        }

        /** Describe the current status of the tuplet collector */
        public enum Status
        {
            TOO_SHORT,
            OK,
            TOO_LONG,
            TOO_MANY,
            OUTSIDE;
        }
    }

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.Ratio maxWidthRatio = new Constant.Ratio(
                2.0,
                "Maximum width of a tuplet sign, as a ratio of the width of another sign it"
                        + " overlaps");

        private final Scale.Fraction maxOrphanShift = new Scale.Fraction(
                1.0,
                "Maximum shift from the middle of its chords for a sign drawn by the PDF");

        private final Constant.Ratio maxCenterShift = new Constant.Ratio(
                0.25,
                "Maximum shift of a tuplet sign from the middle of its chords, as a ratio of their"
                        + " span");

        private final Constant.Ratio minAlternativeGrade = new Constant.Ratio(
                0.6,
                "Minimum grade of a tuplet sign to look for other chords than the closest ones");

        private final Constant.Ratio maxBetterShiftRatio = new Constant.Ratio(
                0.33,
                "Maximum ratio of the shift of a tuplet sign on another staff to its shift on the"
                        + " closer staff, to prefer the other staff");

        private final Scale.Fraction minBetterShiftGap = new Scale.Fraction(
                0.5,
                "Minimum difference between the shifts of a tuplet sign on the closer staff and on"
                        + " another staff, to prefer the other staff");
    }
}
