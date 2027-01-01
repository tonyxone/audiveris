//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                    C h o r d s B u i l d e r                                   //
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
package org.audiveris.omr.sheet.note;

import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.math.GeoUtil;
import org.audiveris.omr.sheet.Part;
import org.audiveris.omr.sheet.ProcessingSwitch;
import org.audiveris.omr.sheet.ProcessingSwitches;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.rhythm.Measure;
import org.audiveris.omr.sheet.vector.VectorChecker;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AbstractBeamInter;
import org.audiveris.omr.sig.inter.AbstractChordInter;
import org.audiveris.omr.sig.inter.HeadChordInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.inter.RestChordInter;
import org.audiveris.omr.sig.inter.RestInter;
import org.audiveris.omr.sig.inter.SmallChordInter;
import org.audiveris.omr.sig.inter.StemInter;
import org.audiveris.omr.sig.relation.AlterHeadRelation;
import org.audiveris.omr.sig.relation.AugmentationRelation;
import org.audiveris.omr.sig.relation.BeamHeadRelation;
import org.audiveris.omr.sig.relation.BeamPortion;
import org.audiveris.omr.sig.relation.BeamStemRelation;
import org.audiveris.omr.sig.relation.ChordStemRelation;
import org.audiveris.omr.sig.relation.HeadHeadRelation;
import org.audiveris.omr.sig.relation.HeadStemRelation;
import org.audiveris.omr.sig.relation.NoExclusion;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.sig.relation.StemAlignmentRelation;
import org.audiveris.omr.sig.relation.StemPortion;
import org.audiveris.omr.sig.relation.Support;
import org.audiveris.omr.util.HorizontalSide;
import static org.audiveris.omr.util.HorizontalSide.LEFT;
import static org.audiveris.omr.util.HorizontalSide.RIGHT;
import org.audiveris.omr.util.Navigable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Rectangle;
import java.awt.geom.Line2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Class <code>ChordsBuilder</code> works, at system level to gather, staff by staff, all
 * notes (heads and rests) into chords.
 * <p>
 * We assume a chord belongs to just one staff. To be modified if a chord could belong to several
 * staves (a part in that case).
 *
 * @author Hervé Bitteur
 */
public class ChordsBuilder
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(ChordsBuilder.class);

    /** To sort head-stem relations left to right. */
    private static final Comparator<Relation> byHeadSide = (Relation o1,
                                                            Relation o2) -> {
        final HorizontalSide s1 = ((HeadStemRelation) o1).getHeadSide();
        final HorizontalSide s2 = ((HeadStemRelation) o2).getHeadSide();

        return s1.compareTo(s2);
    };

    //~ Instance fields ----------------------------------------------------------------------------

    /** The dedicated system. */
    @Navigable(false)
    private final SystemInfo system;

    /** System SIG. */
    private final SIGraph sig;

    /** Heads of the current staff standing on grace notes the PDF draws small. */
    private Set<Inter> graceHeads = Collections.emptySet();

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new <code>ChordsBuilder</code> object.
     *
     * @param system the dedicated system
     */
    public ChordsBuilder (SystemInfo system)
    {
        this.system = system;
        sig = system.getSig();
    }

    //~ Methods ------------------------------------------------------------------------------------

    //-----------------//
    // buildHeadChords //
    //-----------------//
    /**
     * Gather note heads by chords.
     */
    public void buildHeadChords ()
    {
        for (Part part : system.getParts()) {
            // Stem-based chords defined so far in part
            final List<HeadChordInter> stemChords = new ArrayList<>();

            for (Staff staff : part.getStaves()) {
                // Heads in staff
                final List<Inter> heads = sig.inters(staff, HeadInter.class);
                Collections.sort(heads, Inters.byCenterAbscissa);
                logger.debug("Staff#{} heads:{}", staff.getId(), heads.size());

                // Isolated heads (instances of WholeInter or SmallWholeInter) found so far in staff
                final List<HeadInter> wholeHeads = new ArrayList<>();

                // Heads standing on the small heads of a grace group the PDF draws
                graceHeads = VectorChecker.graceHeads(staff, heads);

                for (Inter inter : heads) {
                    final HeadInter head = (HeadInter) inter;

                    if (!connectHead(head, staff, stemChords)) {
                        wholeHeads.add(head);
                    }
                }

                // Aggregate whole heads into isolated or vertical chords
                detectWholeVerticals(wholeHeads);
            }
        }

        // Half notes sharing their stem with a beam group
        splitMixedChords();
        splitVoidBeamedChords();

        // Dispatch head chords by containing measure
        dispatchChords();
    }

    //-----------------//
    // buildRestChords //
    //-----------------//
    /**
     * Allocate a chord for every rest.
     */
    public void buildRestChords ()
    {
        List<Inter> rests = sig.inters(RestInter.class);

        for (Inter rest : rests) {
            RestChordInter chord = new RestChordInter(null);
            sig.addVertex(chord);
            chord.setStaff(system.getClosestStaff(rest.getCenter()));
            chord.addMember(rest);
        }
    }

    //---------------------//
    // checkCanonicalShare //
    //---------------------//
    /**
     * Check if the provided head exhibits a canonical configuration with its 2 stems.
     *
     * @param head provided head
     * @param rels the two head-stem relations
     * @return null if OK, the wrong head side if not OK
     */
    private HorizontalSide checkCanonicalShare (HeadInter head,
                                                List<Relation> rels)
    {
        boolean ok = true;
        final List<StemInter> stems = new ArrayList<>();

        for (HorizontalSide side : HorizontalSide.values()) {
            int idx = (side == LEFT) ? 0 : 1;
            StemPortion expected = (idx == 0) ? StemPortion.STEM_TOP : StemPortion.STEM_BOTTOM;
            HeadStemRelation rel = (HeadStemRelation) rels.get(idx);
            StemInter stem = (StemInter) sig.getOppositeInter(head, rel);
            stems.add(stem);

            Line2D stemLine = stem.computeExtendedLine(head);
            StemPortion portion = rel.getStemPortion(head, stemLine, null);

            if (portion != expected) {
                ok = false;
            }
        }

        if (!ok) {
            // Here we must discard one head-stem connection, but which one?
            // A stem attached to a side portion of a beam can no longer be deleted
            for (HorizontalSide side : HorizontalSide.values()) {
                int idx = (side == LEFT) ? 0 : 1;
                StemInter stem = stems.get(idx);
                Set<HeadInter> remainingHeads = stem.getHeads();
                remainingHeads.remove(head);

                for (Relation rel : sig.getRelations(stem, BeamStemRelation.class)) {
                    BeamStemRelation bsRel = (BeamStemRelation) rel;
                    BeamPortion beamPortion = bsRel.getBeamPortion();

                    if ((beamPortion != BeamPortion.CENTER) && remainingHeads.isEmpty()) {
                        return HorizontalSide.values()[1 - idx];
                    }
                }
            }

            // No beam-stuck stem found, use global quality...
            double leftGrade = stems.get(0).getGrade() * ((Support) rels.get(0)).getGrade();
            double rightGrade = stems.get(1).getGrade() * ((Support) rels.get(1)).getGrade();
            final int idx = (leftGrade < rightGrade) ? 0 : 1;

            return HorizontalSide.values()[idx];
        }

        return null;
    }

    //-------------//
    // connectHead //
    //-------------//
    /**
     * Try to connect the provided head into proper stem-based chord.
     * <p>
     * If a head is linked to a stem then it is part of the "stem-based" chord.
     * If a head is linked to 2 stems, one on left and one on right side on opposite directions,
     * then we have 2 mirrored chords around that same "shared" head which is then duplicated in
     * each mirrored chord.
     * <p>
     * NOTA: Only one head can be "shared" by 2 mirrored chords and it must be the end of each stem.
     * If there are several heads to be shared, then one of the stems is wrong and must be deleted
     * (with its containing chord).
     * <p>
     * Without stem, we may have chords made of a single whole head, or made of a vertical vector of
     * several whole heads.
     *
     * @param head       provided head
     * @param staff      related staff
     * @param stemChords (input/output) stem-based chords defined so far
     * @return true if stem connection was found, false otherwise (no stem, it's a whole)
     */
    private boolean connectHead (HeadInter head,
                                 Staff staff,
                                 List<HeadChordInter> stemChords)
    {
        if (head.isVip()) {
            logger.info("VIP connectHead {}", head);
        }

        // Look for connected stems
        List<Relation> rels = new ArrayList<>(sig.getRelations(head, HeadStemRelation.class));

        if (rels.size() == 2) {
            // A head with 2 stems needs to be logically duplicated
            // REDUCTION step was run before, but wrong head-stem configurations may still exist.
            // Check that configuration is canonical (bottom left, top right)
            // Check that head is the ending of each stem
            Collections.sort(rels, byHeadSide);

            HorizontalSide poorSide = checkCanonicalShare(head, rels);

            if (poorSide != null) {
                Relation poorRel = rels.get((poorSide == LEFT) ? 0 : 1);
                StemInter poorStem = (StemInter) sig.getOppositeInter(head, poorRel);
                sig.removeEdge(poorRel);
                rels.remove(poorRel);

                if (poorStem.getHeads().isEmpty()) {
                    logger.info("Deleting {} on {} side of {}", poorStem, poorSide, head);
                    remove(poorStem, stemChords);
                }
            }

            if (rels.size() == 2) {
                final Relation weakRel = getWeakFreeRelation(head, rels);

                if (weakRel != null) {
                    final StemInter weakStem = (StemInter) sig.getOppositeInter(head, weakRel);
                    sig.removeEdge(weakRel);
                    rels.remove(weakRel);

                    if (weakStem.getHeads().isEmpty()) {
                        logger.debug("Deleting weak {} shared by {}", weakStem, head);
                        remove(weakStem, stemChords);
                    }
                }
            }
        }

        if (rels.isEmpty()) {
            return false;
        }

        HeadInter mirrorHead = null;

        for (Relation rel : rels) {
            StemInter stem = (StemInter) sig.getOppositeInter(head, rel);

            if (rels.size() == 2) {
                if (((HeadStemRelation) rel).getHeadSide() == RIGHT) {
                    mirrorHead = head;
                    head = duplicateHead(head, stem);
                    head.setStaff(staff);
                    staff.addNote(head);
                }
            }

            // Look for compatible existing chord
            List<HeadChordInter> chords = getStemChords(stem, stemChords);
            final HeadChordInter chord;

            if (!chords.isEmpty()) {
                // At this point, we have exactly one chord per stem, so join the chord
                chord = chords.get(0);
                chord.addMember(head);
            } else {
                // Create a brand-new stem-based chord. A head read on a grace note the PDF draws
                // small makes a small chord, played as a grace note and not in time
                if (!head.getShape().isSmallHead() && graceHeads.contains(head)
                        && isGraceGroup(stem)) {
                    head.setSmallShape();
                }

                boolean isSmall = head.getShape().isSmallHead();
                chord = isSmall ? new SmallChordInter(null) : new HeadChordInter(null);
                sig.addVertex(chord);
                chord.setStem(stem);
                chord.addMember(head);
                stemChords.add(chord);
            }

            if (mirrorHead != null) {
                sig.addEdge(head, mirrorHead.getChord(), new NoExclusion());
                sig.addEdge(head.getChord(), mirrorHead, new NoExclusion());
            }
        }

        return true;
    }

    //---------------------//
    // getWeakFreeRelation //
    //---------------------//
    /**
     * Report the link of a shared head to a stem too weak to make a chord of its own.
     * <p>
     * The vertical stroke of an accidental just after a head can be read as a second stem,
     * which splits the head into two chords: the real one and a false quarter.
     * Such a stem carries no beam and no other head, and its link to the head is weak.
     *
     * @param head the shared head
     * @param rels the two head-stem relations of the head
     * @return the weakest of such relations, or null if none
     */
    private Relation getWeakFreeRelation (HeadInter head,
                                          List<Relation> rels)
    {
        final double minGrade = constants.minSharedStemGrade.getValue();
        HeadStemRelation weakest = null;

        for (Relation rel : rels) {
            final HeadStemRelation hs = (HeadStemRelation) rel;

            if (hs.getGrade() >= minGrade) {
                continue;
            }

            final StemInter stem = (StemInter) sig.getOppositeInter(head, rel);

            if ((stem.getHeads().size() > 1) || !sig.getRelations(stem, BeamStemRelation.class)
                    .isEmpty()) {
                continue;
            }

            if ((weakest == null) || (hs.getGrade() < weakest.getGrade())) {
                weakest = hs;
            }
        }

        return weakest;
    }

    //--------------//
    // isGraceGroup //
    //--------------//
    /**
     * Tell whether all the heads beamed with the stem, if any, are black and stand on grace
     * notes the PDF draws small: a small head beamed with regular ones is no grace note, nor
     * is a small hollow head, a cue note played in time.
     */
    private boolean isGraceGroup (StemInter stem)
    {
        for (Relation rel : sig.getRelations(stem, HeadStemRelation.class)) {
            final Shape shape = sig.getOppositeInter(stem, rel).getShape();

            if ((shape != Shape.NOTEHEAD_BLACK) && (shape != Shape.NOTEHEAD_BLACK_SMALL)) {
                return false;
            }
        }

        for (AbstractBeamInter beam : stem.getBeams()) {
            for (StemInter other : beam.getStems()) {
                for (Relation rel : sig.getRelations(other, HeadStemRelation.class)) {
                    final Inter head = sig.getOppositeInter(other, rel);

                    if ((head.getShape() != Shape.NOTEHEAD_BLACK) && (head.getShape()
                            != Shape.NOTEHEAD_BLACK_SMALL)) {
                        return false;
                    }

                    if (!head.getShape().isSmallHead() && !graceHeads.contains(head)) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    //----------------------//
    // detectWholeVerticals //
    //----------------------//
    /**
     * Review the provided collection of whole heads in a staff to come up with either
     * single-note chords or vertical chords.
     *
     * @param wholeHeads the provided list of whole heads (no stem) in current staff
     */
    private void detectWholeVerticals (List<HeadInter> wholeHeads)
    {
        final ProcessingSwitches switches = system.getSheet().getStub().getProcessingSwitches();
        final boolean multiWhole = switches.getValue(ProcessingSwitch.multiWholeHeadChords);
        final int maxDeltaPitch = constants.maxDeltaPitch.getValue();
        final Scale scale = system.getSheet().getScale();
        final int maxHorizontalGap = scale.toPixels(constants.maxHorizontalGap);

        Collections.sort(wholeHeads, Inters.byCenterOrdinate);

        for (int i = 0, iBreak = wholeHeads.size(); i < iBreak; i++) {
            final HeadInter h1 = wholeHeads.get(i);
            AbstractChordInter chord = h1.getChord();

            if (chord != null) {
                continue; // Head already included in a chord
            }

            // Start a brand new stem-less chord (whole note)
            chord = new HeadChordInter(null);
            sig.addVertex(chord);
            chord.setStaff(h1.getStaff());
            chord.addMember(h1);

            if (multiWhole) {
                // Try to gather wholes below
                int p1 = (int) Math.rint(h1.getPitch());

                for (HeadInter h2 : wholeHeads.subList(i + 1, iBreak)) {
                    final int p2 = (int) Math.rint(h2.getPitch());

                    if (p2 > (p1 + maxDeltaPitch)) {
                        break; // Vertical gap is too large, this is the end for current chord
                    }

                    // Check horizontal fit: direct overlap or very close horizontally
                    final Rectangle bChord = chord.getBounds();
                    final Rectangle b2 = h2.getBounds();
                    final boolean xMatch = GeoUtil.xGap(bChord, b2) <= maxHorizontalGap;

                    if (xMatch) {
                        chord.addMember(h2);
                        p1 = p2;
                    }
                }
            }
        }
    }

    //------------------//
    // splitMixedChords //
    //------------------//
    /**
     * Split every chord which mixes black heads and void heads, when the PDF draws them all.
     * <p>
     * Such heads belong to two voices which share their stem. The black side keeps the chord, its
     * stem and beams if any. The half side gets a chord of its own, on a copy of the stem.
     */
    private void splitMixedChords ()
    {
        for (Inter inter : sig.inters(HeadChordInter.class)) {
            final HeadChordInter chord = (HeadChordInter) inter;
            final StemInter stem = chord.getStem();

            if ((chord instanceof SmallChordInter) || (stem == null) || (stem.getGlyph() == null)) {
                continue;
            }

            final List<Inter> halves = new ArrayList<>();
            final List<Inter> blacks = new ArrayList<>();

            for (Inter note : chord.getMembers()) {
                if (note.getShape() == Shape.NOTEHEAD_VOID) {
                    halves.add(note);
                } else {
                    blacks.add(note);
                }
            }

            final int dir = chord.getStemDir();

            if (halves.isEmpty() || blacks.isEmpty() || (dir == 0) //
                    || !halves.stream().allMatch(
                            note -> (note.getMirror() == null) && VectorChecker.isDrawn(note))
                    || !blacks.stream().allMatch(
                            note -> (note.getShape() == Shape.NOTEHEAD_BLACK) && VectorChecker
                                    .isDrawn(note))) {
                continue;
            }

            // From the first half head to the beams or the stem tail, within the stem pixels
            final Rectangle stemBox = stem.getGlyph().getBounds();
            final int yMax = stemBox.y + stemBox.height - 1;
            int yHead = halves.get(0).getCenter().y;

            for (Inter half : halves) {
                final int y = half.getCenter().y;
                yHead = (dir > 0) ? Math.min(yHead, y) : Math.max(yHead, y);
            }

            int yTail = (dir > 0) ? yMax : stemBox.y;

            for (Relation rel : sig.getRelations(stem, BeamStemRelation.class)) {
                final int y = (int) Math.rint(
                        ((BeamStemRelation) rel).getExtensionPoint().getY());
                yTail = (dir > 0) ? Math.min(yTail, y) : Math.max(yTail, y);
            }

            yHead = Math.max(stemBox.y, Math.min(yMax, yHead));
            yTail = Math.max(stemBox.y, Math.min(yMax, yTail));

            if (((yTail - yHead) * dir) <= 0) {
                continue;
            }

            final StemInter halfStem = stem.extractSubStem(yHead, yTail);
            sig.addEdge(halfStem, stem, new StemAlignmentRelation());

            final HeadChordInter halfChord = new HeadChordInter(chord.getGrade());
            sig.addVertex(halfChord);
            halfChord.setStaff(chord.getStaff());
            halfChord.setStem(halfStem);
            sig.addEdge(halfChord, chord, new NoExclusion());

            for (Inter half : halves) {
                for (Relation rel : sig.getRelations(half, HeadStemRelation.class)) {
                    if (sig.getOppositeInter(half, rel) == stem) {
                        sig.removeEdge(rel);
                        sig.addEdge(half, halfStem, rel);
                    }
                }

                chord.removeMember(half);
                halfChord.addMember(half);
                sig.addEdge(half, stem, new NoExclusion());
                sig.addEdge(half, chord, new NoExclusion());
            }

            for (Inter black : blacks) {
                sig.addEdge(black, halfStem, new NoExclusion());
                sig.addEdge(black, halfChord, new NoExclusion());
            }

            for (AbstractBeamInter beam : chord.getBeams()) {
                sig.addEdge(beam, halfStem, new NoExclusion());
            }

            logger.debug("Half chord {} split from mixed {}", halfChord, chord);
        }
    }

    //-----------------------//
    // splitVoidBeamedChords //
    //-----------------------//
    /**
     * Split every chord of void heads whose stem carries beams, when the PDF confirms
     * the heads are void.
     * <p>
     * Such heads are those of a half note sharing its stem with a beam group, the group
     * counting them as its first note. The beam side keeps the chord, its stem and beams. The
     * half side gets a mirror chord, on the stem portion between the heads and the beams.
     * <p>
     * Without the PDF, void heads on a beamed stem are left as they are: most are misread
     * black heads.
     */
    private void splitVoidBeamedChords ()
    {
        for (Inter inter : sig.inters(HeadChordInter.class)) {
            final HeadChordInter chord = (HeadChordInter) inter;

            if ((chord instanceof SmallChordInter) || chord.getBeams().isEmpty()) {
                continue;
            }

            final List<Inter> notes = chord.getMembers();

            if (notes.isEmpty() || !notes.stream().allMatch(
                    note -> (note.getShape() == Shape.NOTEHEAD_VOID) && (note.getMirror() == null)
                            && VectorChecker.isDrawn(note))) {
                continue;
            }

            final StemInter stem = chord.getStem();
            final List<AbstractBeamInter> beams = chord.getBeams();
            final AbstractBeamInter headBeam = beams.get(beams.size() - 1);
            final BeamStemRelation bs = (BeamStemRelation) sig.getRelation(
                    headBeam,
                    stem,
                    BeamStemRelation.class);

            if ((bs == null) || (stem.getGlyph() == null)) {
                continue;
            }

            // From the head end of the stem to the beam, within the stem pixels
            final Rectangle stemBox = stem.getGlyph().getBounds();
            final int yStart = (chord.getStemDir() > 0) ? stemBox.y : (stemBox.y + stemBox.height
                    - 1);
            final int yStop = Math.max(
                    stemBox.y,
                    Math.min(
                            stemBox.y + stemBox.height - 1,
                            (int) Math.rint(bs.getExtensionPoint().getY())));
            final StemInter halfStem = stem.extractSubStem(yStart, yStop);
            sig.addEdge(halfStem, stem, new StemAlignmentRelation());

            final HeadChordInter halfChord = chord.duplicate(false);
            halfChord.setStem(halfStem);

            // Half heads hang on the half stem, and each head overlaps the stem of the other side
            for (Inter note : halfChord.getMembers()) {
                for (Relation hs : sig.getRelations(note.getMirror(), HeadStemRelation.class)) {
                    sig.addEdge(note, halfStem, hs.duplicate());
                }

                sig.addEdge(note, stem, new NoExclusion());
                sig.addEdge(note.getMirror(), halfStem, new NoExclusion());
                chord.getStaff().addNote((HeadInter) note);
            }

            for (AbstractBeamInter beam : beams) {
                sig.addEdge(beam, halfStem, new NoExclusion());
            }

            logger.debug("Half chord {} split from beamed {}", halfChord, chord);
        }
    }

    //----------------//
    // dispatchChords //
    //----------------//
    private void dispatchChords ()
    {
        for (Inter inter : sig.inters(AbstractChordInter.class)) {
            AbstractChordInter chord = (AbstractChordInter) inter;
            Part part = chord.getPart();
            Measure measure = part.getMeasureAt(chord.getCenter());

            // Safer for staves very close to each other
            if (measure == null) {
                measure = part.getMeasureAt(chord.getHeadLocation());
            }

            if (measure != null) {
                // Case of chord which have changed of containing measure
                // while being built head after head
                final Measure chordMeasure = chord.getMeasure();
                if ((chordMeasure != null) && (chordMeasure != measure)) {
                    chordMeasure.removeInter(chord);
                }

                measure.addInter(chord);
            } else {
                logger.warn("No containing measure for {}", inter);
            }
        }
    }

    //---------------//
    // duplicateHead //
    //---------------//
    /**
     * Duplicate a note head which is shared between a stem on left and a stem on right.
     *
     * @param head      the head at hand (which will be the "left" head)
     * @param rightStem the stem on right
     * @return the duplicated head (for the "right" side)
     */
    private HeadInter duplicateHead (HeadInter head,
                                     StemInter rightStem)
    {
        // Handle inters
        final HeadInter leftHead = head;
        final HeadInter rightHead;

        // TODO: perhaps duplicate void -> black when flag/beam involved
        // But in this CHORDS step, the beams exist but not the flags yet
        rightHead = leftHead.duplicate();
        leftHead.getSig().addVertex(rightHead);
        rightHead.setMirror(leftHead);

        // Handle relations as well
        Set<Relation> supports = sig.getRelations(leftHead, Support.class);

        for (Relation rel : supports) {
            if (rel instanceof HeadStemRelation) {
                // Move right-located stem from left head to new (right) head.
                // Whatever the side, avoid overlap exclusion between those heads and stems
                StemInter stem = (StemInter) sig.getOppositeInter(leftHead, rel);
                HorizontalSide side = ((HeadStemRelation) rel).getHeadSide();

                if (side == LEFT) {
                    sig.addEdge(rightHead, stem, new NoExclusion());
                } else {
                    sig.removeEdge(rel);
                    sig.addEdge(rightHead, stem, rel);
                    sig.addEdge(leftHead, stem, new NoExclusion());
                }
            } else if (rel instanceof BeamHeadRelation) {
                // Move right-located beams from left head to new (right) head
                AbstractBeamInter beam = (AbstractBeamInter) sig.getOppositeInter(leftHead, rel);

                if (sig.getRelation(beam, rightStem, BeamStemRelation.class) != null) {
                    sig.removeEdge(rel);
                    sig.addEdge(beam, rightHead, rel);
                }
            } else if (rel instanceof HeadHeadRelation) {
                // Supporting head must be on *same* stem
                HeadInter otherHead = (HeadInter) sig.getOppositeInter(leftHead, rel);

                if (otherHead.getCenter().y < head.getCenter().y) {
                    // Migrate this relation from left mirror to right mirror
                    sig.removeEdge(rel);
                    sig.insertSupport(otherHead, rightHead, HeadHeadRelation.class);
                }
            } else if (rel instanceof AlterHeadRelation) {
                // TODO
            } else if (rel instanceof AugmentationRelation) {
                // To which head(s) does the dot apply?
                // This method runs in CHORDS step, and flags are not yet available (only beams are)
                // So we must postpone the decision.
            }
        }

        return rightHead;
    }

    //---------------//
    // getStemChords //
    //---------------//
    /**
     * Report the chord(s) currently attached to the provided stem.
     * <p>
     * We can have:
     * <ul>
     * <li>No chord found, simply because this stem has not yet been processed.</li>
     * <li>One chord found, this is the normal case.</li>
     * <li>Two chords found, when the same stem is "shared" by two chords (as in complex structures
     * in Dichterliebe example).</li>
     * </ul>
     *
     * @param stem       the provided stem
     * @param stemChords all stem-based chords already defined in part at hand
     * @return the perhaps empty collection of chords found for this stem
     */
    private List<HeadChordInter> getStemChords (StemInter stem,
                                                List<HeadChordInter> stemChords)
    {
        final List<HeadChordInter> found = new ArrayList<>();

        for (HeadChordInter chord : stemChords) {
            if (chord.getStem() == stem) {
                found.add(chord);
            }
        }

        return found;
    }

    //--------//
    // remove //
    //--------//
    /**
     * Remove the provided poor stem, and the chord it may be part of.
     *
     * @param poorStem   the stem to delete
     * @param stemChords the chords created so far
     */
    private void remove (StemInter poorStem,
                         List<HeadChordInter> stemChords)
    {
        // Make sure we have not already created a chord around the poor stem
        for (Relation rel : sig.getRelations(poorStem, ChordStemRelation.class)) {
            HeadChordInter chord = (HeadChordInter) sig.getOppositeInter(poorStem, rel);
            stemChords.remove(chord);
            chord.remove();
        }

        // Delete stem from sig
        poorStem.remove();
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.Integer maxDeltaPitch = new Constant.Integer(
                "pitch",
                12,
                "Maximum delta pitch between two wholes in the same chord");

        private final Scale.Fraction maxHorizontalGap = new Scale.Fraction(
                0.5,
                "Maximum horizontal gap between two wholes in the same chord");

        private final Constant.Ratio minSharedStemGrade = new Constant.Ratio(
                0.5,
                "Minimum link grade for a stem with no beam and no other head to share a head");
    }
}
