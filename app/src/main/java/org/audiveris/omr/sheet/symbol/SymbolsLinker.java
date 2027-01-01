//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                    S y m b o l s L i n k e r                                   //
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
package org.audiveris.omr.sheet.symbol;

import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Glyph;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.rhythm.MeasureStack;
import org.audiveris.omr.sheet.rhythm.TupletsBuilder;
import org.audiveris.omr.sheet.vector.VectorChecker;
import org.audiveris.omr.sheet.vector.VectorSymbols;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AbstractChordInter;
import org.audiveris.omr.sig.inter.AlterInter;
import org.audiveris.omr.sig.inter.BeamGroupInter;
import org.audiveris.omr.sig.inter.DynamicsInter;
import org.audiveris.omr.sig.inter.FermataInter;
import org.audiveris.omr.sig.inter.HeadChordInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.inter.KeyAlterInter;
import org.audiveris.omr.sig.inter.KeyInter;
import org.audiveris.omr.sig.inter.NumberInter;
import org.audiveris.omr.sig.inter.OctaveShiftInter;
import org.audiveris.omr.sig.inter.OrnamentInter;
import org.audiveris.omr.sig.inter.PedalInter;
import org.audiveris.omr.sig.inter.SentenceInter;
import org.audiveris.omr.sig.inter.SlurInter;
import org.audiveris.omr.sig.inter.SmallChordInter;
import org.audiveris.omr.sig.inter.StemInter;
import org.audiveris.omr.sig.inter.WedgeInter;
import org.audiveris.omr.sig.relation.AlterHeadRelation;
import org.audiveris.omr.sig.relation.ChordGraceRelation;
import org.audiveris.omr.sig.relation.Link;
import org.audiveris.omr.sig.relation.NoExclusion;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.sig.relation.SlurHeadRelation;
import org.audiveris.omr.util.HorizontalSide;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Rectangle;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Class <code>SymbolsLinker</code> defines final relations between certain symbols.
 * <p>
 * This process can take place only when chords candidates have survived all reductions.
 *
 * @author Hervé Bitteur
 */
public class SymbolsLinker
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(SymbolsLinker.class);

    //~ Instance fields ----------------------------------------------------------------------------

    /** Dedicated system. */
    private final SystemInfo system;

    /** SIG for the system. */
    private final SIGraph sig;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new <code>SymbolsLinker</code> object.
     *
     * @param system the dedicated system
     */
    public SymbolsLinker (SystemInfo system)
    {
        this.system = system;

        sig = system.getSig();
    }

    //~ Methods ------------------------------------------------------------------------------------

    //----------------------//
    // linkAugmentationDots //
    //----------------------//
    /**
     * Harmonize augmentation dots for each chord.
     * This may discard some augmentation dots.
     */
    private void linkAugmentationDots ()
    {
        for (MeasureStack stack : system.getStacks()) {
            for (AbstractChordInter chord : stack.getStandardChords()) {
                chord.countDots();
            }
        }
    }

    //--------------//
    // linkDynamics //
    //--------------//
    private void linkDynamics ()
    {
        for (Inter inter : sig.inters(DynamicsInter.class)) {
            DynamicsInter dynamics = (DynamicsInter) inter;

            try {
                dynamics.linkWithChord();
            } catch (Exception ex) {
                logger.warn("Error in linkDynamics for {} {}", inter, ex.toString(), ex);
            }
        }
    }

    //--------------//
    // linkFermatas //
    //--------------//
    /**
     * Try to link any fermata with chords (head or rest) or barline.
     * If not successful, the fermata candidate is deleted.
     */
    private void linkFermatas ()
    {
        final int profile = system.getProfile();
        final List<Inter> fermatas = sig.inters(FermataInter.class);

        for (Inter fInter : fermatas) {
            final FermataInter fermata = (FermataInter) fInter;

            try {
                if (fermata.isVip()) {
                    logger.info("VIP linkFermatas on {}", fermata);
                }

                // Look for a related barline
                if (!fermata.linkWithBarline(profile)) {
                    // Look for a chord (head or rest) related to this fermata
                    if (!fermata.linkWithChord(profile)) {
                        // No link to barline, no link to chord, discard it
                        fermata.remove();
                    }
                }
            } catch (Exception ex) {
                logger.warn("Error in linkFermatas for {} {}", fermata, ex.toString(), ex);
            }
        }
    }

    //------------//
    // linkGraces //
    //------------//
    /**
     * Link grace chords at their standard chord with a ChordGraceRelation.
     * <p>
     * This applies only to the right-most chord of a grace group.
     */
    private void linkGraces ()
    {
        SmallLoop:
        for (Inter chordInter : sig.inters(SmallChordInter.class)) {
            final SmallChordInter smallChord = (SmallChordInter) chordInter;

            if (smallChord.isVip()) {
                logger.info("VIP linkGraces for {}", smallChord);
            }

            // If part of a beam group, focus only on the right-most small chord
            final BeamGroupInter beamGroup = smallChord.getBeamGroup();
            if (beamGroup != null) {
                final List<AbstractChordInter> siblings = beamGroup.getChords();
                if (!siblings.isEmpty() && (smallChord != siblings.get(siblings.size() - 1))) {
                    continue;
                }
            }

            try {
                // Check indirect relation: grace-head <- slur <- chord-head
                for (Inter interNote : smallChord.getNotes()) {
                    for (Relation rel : sig.getRelations(interNote, SlurHeadRelation.class)) {
                        final SlurHeadRelation shRel = (SlurHeadRelation) rel;
                        if (shRel.getSide() == HorizontalSide.LEFT) {
                            final SlurInter slur = (SlurInter) sig.getOppositeInter(interNote, rel);
                            final HeadInter head = slur.getHead(HorizontalSide.RIGHT);

                            if (head != null) {
                                final HeadChordInter ch = head.getChord();
                                sig.addEdge(ch, smallChord, new ChordGraceRelation());
                                continue SmallLoop;
                            }
                        }
                    }
                }

                // No slur, use proximity
                final Collection<Link> links = smallChord.searchLinks(system);
                if (!links.isEmpty()) {
                    final Link link = links.iterator().next();
                    link.applyTo(smallChord);
                }
            } catch (Exception ex) {
                logger.warn("Error in linkGraces for {} {}", smallChord, ex.toString(), ex);
            }
        }
    }

    //-------------//
    // linkNumbers //
    //-------------//
    /**
     * Link and convert all NumberInter's.
     */
    private void linkNumbers ()
    {
        for (Inter inter : sig.inters(NumberInter.class)) {
            final NumberInter nb = (NumberInter) inter;

            try {
                nb.linkAndConvert();
                nb.remove(); // Even if not linked!
            } catch (Exception ex) {
                logger.warn("Error in linkNumbers for {} {}", nb, ex.toString(), ex);
            }
        }
    }

    //------------------//
    // linkOctaveShifts //
    //------------------//
    /**
     * Link an OctaveShift (left and right) to proper chords if any.
     */
    private void linkOctaveShifts ()
    {
        for (Inter inter : sig.inters(OctaveShiftInter.class)) {
            final OctaveShiftInter os = (OctaveShiftInter) inter;

            try {
                if (os.isVip()) {
                    logger.info("VIP linkOctaveShifts for {}", os);
                }

                final Collection<Link> links = os.searchLinks(system);

                if (!links.isEmpty()) {
                    for (Link link : links) {
                        link.applyTo(os);
                    }
                } else {
                    logger.info("No chord linked to {} at {}", os, os.getCenter());
                }
            } catch (Exception ex) {
                logger.warn("Error in linkOctaveShifts for {} {}", os, ex.toString(), ex);
            }
        }
    }

    //------------//
    // linkPedals //
    //------------//
    /**
     * Link Pedal (start or stop) to proper chord if any.
     */
    private void linkPedals ()
    {
        for (Inter inter : sig.inters(PedalInter.class)) {
            final PedalInter pedal = (PedalInter) inter;

            try {
                if (pedal.isVip()) {
                    logger.info("VIP linkPedal for {}", pedal);
                }

                final Collection<Link> links = pedal.searchLinks(system);

                if (!links.isEmpty()) {
                    Link link = links.iterator().next();
                    link.applyTo(pedal);
                } else {
                    logger.debug("No chord above {}", pedal);
                    pedal.setAbnormal(true);
                }
            } catch (Exception ex) {
                logger.warn("Error in linkPedals for {} {}", pedal, ex.toString(), ex);
            }
        }
    }

    //-----------//
    // linkTexts //
    //-----------//
    /**
     * Link text interpretations, according to their role, with their related entity if any.
     */
    private void linkTexts ()
    {
        for (Inter sInter : sig.inters(SentenceInter.class)) {
            final SentenceInter sentence = (SentenceInter) sInter;
            sentence.link(system);
        }
    }

    //-------------//
    // linkTuplets //
    //-------------//
    /**
     * Link tuplet inters to their relevant chords.
     */
    private void linkTuplets ()
    {
        for (MeasureStack stack : system.getStacks()) {
            new TupletsBuilder(stack).linkStackTuplets();
        }
    }

    //------------//
    // linkWedges //
    //------------//
    /**
     * Link wedges (left and right sides) to proper chords if any.
     */
    private void linkWedges ()
    {
        for (Inter inter : sig.inters(WedgeInter.class)) {
            try {
                if (inter.isVip()) {
                    logger.info("VIP linkWedges for {}", inter);
                }

                final WedgeInter wedge = (WedgeInter) inter;
                final Collection<Link> links = wedge.searchLinks(system);

                for (Link link : links) {
                    link.applyTo(wedge);
                }
            } catch (Exception ex) {
                logger.warn("Error in linkWedges for {} {}", inter, ex.toString(), ex);
            }
        }
    }

    //---------//
    // process //
    //---------//
    /**
     * Process all links.
     */
    public void process ()
    {
        linkDynamics();
        linkTexts();
        linkPedals();
        linkWedges();
        linkFermatas();
        linkGraces();
        linkAugmentationDots();
        linkTuplets();
        linkOctaveShifts();
        linkNumbers();
        linkDrawnOrnaments();

        // Check for any key signature change (before "abnormal" alters are removed)
        addMissedAlters();
        KeyInter.lookupCandidates(system);
    }

    //--------------------//
    // linkDrawnOrnaments //
    //--------------------//
    /**
     * Make sure of the ornaments a vector PDF draws. One not read yet is proposed again, now
     * that the chords are known, since a misread symbol may have stood in its way. And a slur
     * that crosses one, as a slur over a short trill often does, is kept from excluding it.
     */
    private void linkDrawnOrnaments ()
    {
        final int margin = system.getSheet().getInterline() / 2;
        final List<Inter> headChords = sig.inters(HeadChordInter.class);
        Collections.sort(headChords, Inters.byAbscissa);

        for (Map.Entry<Glyph, VectorSymbols.Kind> entry : VectorChecker.drawnOrnaments(system)
                .entrySet()) {
            final Glyph glyph = entry.getKey();
            final Rectangle around = glyph.getBounds();
            around.grow(margin, margin);

            final List<Inter> ornaments = new ArrayList<>(sig.inters(OrnamentInter.class)
                    .stream().filter(o -> o.getBounds().intersects(around)).toList());

            if (ornaments.isEmpty()) {
                final OrnamentInter ornament = OrnamentInter.createValidAdded(
                        glyph,
                        VectorChecker.ornamentShape(entry.getValue()),
                        constants.drawnOrnamentGrade.getValue(),
                        system,
                        headChords);

                if (ornament == null) {
                    continue;
                }

                logger.debug("{} read from the PDF", ornament);
                ornaments.add(ornament);
            }

            for (Inter ornament : ornaments) {
                ornament.setGrade(Math.max(ornament.getGrade(), constants.drawnOrnamentGrade
                        .getValue()));

                for (Inter slur : sig.inters(SlurInter.class)) {
                    if (slur.getBounds().intersects(ornament.getBounds())) {
                        Relation exclusion;

                        while ((exclusion = sig.getExclusion(ornament, slur)) != null) {
                            sig.removeEdge(exclusion);
                        }

                        if (!sig.containsEdge(ornament, slur) && !sig.containsEdge(slur, ornament)) {
                            sig.addEdge(ornament, slur, new NoExclusion());
                        }
                    }
                }
            }
        }
    }

    //--------------//
    // overlapsHead //
    //--------------//
    /**
     * Whether a box touches a note head or a stem: an alter linked to its own head would beat
     * that other head or stem in their exclusion, however small their overlap, and a note
     * would be lost.
     */
    private static boolean overlapsHead (Rectangle box,
                                         List<Inter> heads)
    {
        for (Inter head : heads) {
            if (box.intersects(head.getBounds())) {
                return true;
            }
        }

        return false;
    }

    //-----------------//
    // addMissedAlters //
    //-----------------//
    /**
     * Add the naturals, sharps, flats and doubles a vector PDF draws where the image analysis
     * found no alter: the naturals of a key change, after a barline and before a new time
     * signature, can get lost with them, and the notes keep the old key; the accidental of a
     * note, close to its head or to another accidental, can be missed too, and the note sounds
     * the key. Each is linked to its head, if any. Those that make no key and have no head are
     * removed later as abnormal.
     */
    private void addMissedAlters ()
    {
        final List<Rectangle> known = new ArrayList<>();

        for (Inter inter : sig.inters(AlterInter.class)) {
            known.add(inter.getBounds());
        }

        // Heads and stems an added alter must not touch: a stem left with no head, as one read
        // on the alter itself, does not count
        final List<Inter> heads = sig.inters(HeadInter.class);
        heads.addAll(sig.inters(StemInter.class).stream().filter(
                stem -> !((StemInter) stem).getHeads().isEmpty()).toList());

        for (Shape shape : new Shape[] {
                Shape.NATURAL,
                Shape.SHARP,
                Shape.FLAT,
                Shape.DOUBLE_SHARP,
                Shape.DOUBLE_FLAT }) {
            for (Glyph glyph : VectorChecker.missedGlyphs(system, shape, known, true)) {
                final Staff staff = system.getClosestStaff(glyph.getCenter2D());

                if (staff == null) {
                    continue;
                }

                final AlterInter alter = AlterInter.create(
                        glyph,
                        shape,
                        constants.drawnAlterGrade.getValue(),
                        staff);
                final Collection<Link> links = alter.searchLinks(system);

                // In a chord, accidentals stand close to its heads and stem: those of the chord
                // it alters may touch it, and are kept from excluding it; another chord's not
                final List<Inter> own = new ArrayList<>();

                for (Link link : links) {
                    if (link.partner instanceof HeadInter head && (head.getChord() != null)) {
                        own.addAll(head.getChord().getNotes());

                        if (head.getChord().getStem() != null) {
                            own.add(head.getChord().getStem());
                        }
                    }
                }

                final List<Inter> others = new ArrayList<>(heads);
                others.removeAll(own);

                if (overlapsHead(glyph.getBounds(), others)) {
                    continue;
                }

                sig.addVertex(alter);
                known.add(alter.getBounds());

                for (Link link : links) {
                    link.applyTo(alter);
                }

                for (Inter inter : own) {
                    if (inter.getBounds().intersects(glyph.getBounds())
                            && !sig.containsEdge(alter, inter)) {
                        sig.addEdge(alter, inter, new NoExclusion());
                    }
                }

                logger.debug("{} read from the PDF", alter);
            }
        }

        // The farthest accidentals of a chord with many make columns too far from its heads.
        // Linked to a head of another pitch only, as the flat of the A flat in a chord of bar 91
        // of Beethoven's last sonata, taken by the B displaced left of the chord, an accidental
        // gets the head of its pitch past its column, if any.
        //
        // On a scan, this holds for the accidentals that are well recognized.
        final List<Inter> alters = sig.inters(AlterInter.class);
        final boolean scanned = VectorSymbols.of(system.getSheet()).isEmpty();
        final double minScannedGrade = constants.minScannedAlterGrade.getValue();

        for (Inter inter : alters) {
            if ((inter instanceof KeyAlterInter) || !(VectorChecker.isDrawn(inter)
                    || (scanned && (inter.getGrade() >= minScannedGrade)))) {
                continue;
            }

            final AlterInter alter = (AlterInter) inter;
            final Set<Relation> rels = sig.getRelations(alter, AlterHeadRelation.class);

            if (rels.isEmpty()) {
                for (Link link : alter.searchLinksPast(system, alters)) {
                    link.applyTo(alter);
                }
            } else if (rels.stream().noneMatch(rel -> alter.isOnPitch(sig.getOppositeInter(alter,
                    rel)))) {
                final Collection<Link> links = alter.searchLinksPast(system, alters);

                if (!links.isEmpty() && links.stream().allMatch(link -> alter.isOnPitch(
                        link.partner))) {
                    for (Relation rel : rels) {
                        sig.removeEdge(rel);
                    }

                    for (Link link : links) {
                        link.applyTo(alter);
                    }
                }
            }
        }
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.Ratio drawnOrnamentGrade = new Constant.Ratio(
                0.8,
                "Grade given to an ornament that the PDF draws");

        private final Constant.Ratio minScannedAlterGrade = new Constant.Ratio(
                0.7,
                "Minimum grade for an accidental of a scan, to be linked past other accidentals");

        private final Constant.Ratio drawnAlterGrade = new Constant.Ratio(
                0.8,
                "Grade of an alter read from the PDF");
    }
}
