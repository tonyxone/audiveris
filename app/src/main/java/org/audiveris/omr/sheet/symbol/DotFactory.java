//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                       D o t F a c t o r y                                      //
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

import org.audiveris.omr.classifier.Evaluation;
import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Glyph;
import org.audiveris.omr.glyph.Grades;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.math.GeoUtil;
import org.audiveris.omr.math.Rational;
import org.audiveris.omr.sheet.Part;
import org.audiveris.omr.sheet.PartBarline;
import org.audiveris.omr.sheet.ProcessingSwitch;
import org.audiveris.omr.sheet.ProcessingSwitches;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.rhythm.Measure;
import org.audiveris.omr.sheet.rhythm.MeasureStack;
import org.audiveris.omr.sheet.vector.VectorChecker;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.ArticulationInter;
import org.audiveris.omr.sig.inter.AugmentationDotInter;
import org.audiveris.omr.sig.inter.BarlineInter;
import org.audiveris.omr.sig.inter.HeadChordInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.inter.LedgerInter;
import org.audiveris.omr.sig.inter.RepeatDotInter;
import org.audiveris.omr.sig.inter.StaffBarlineInter;
import org.audiveris.omr.sig.relation.AugmentationRelation;
import org.audiveris.omr.sig.relation.Link;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.sig.relation.RepeatDotBarRelation;
import org.audiveris.omr.sig.relation.RepeatDotPairRelation;
import org.audiveris.omr.util.HorizontalSide;
import static org.audiveris.omr.util.HorizontalSide.LEFT;
import org.audiveris.omrdataset.api.OmrShape;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Class <code>DotFactory</code> is a companion of {@link InterFactory}, dedicated to the
 * interpretation of dot-shaped symbols.
 * <p>
 * Some dot processing can be done instantly while the symbol is being built, other dot processing
 * may require symbols nearby and thus can take place only when all other symbols have been built.
 * Hence implementing methods are named "instant*()" or "late*()" respectively.
 * <p>
 * A dot can be:
 * <ul>
 * <li>a part of a repeat sign (upper or lower dot),
 * <li>a staccato sign,
 * <li>an augmentation dot (first or second dot), [TODO: Handle augmentation dot for mirrored notes]
 * <li>a dot of an ending indication, [TODO: Handle dot in ending]
 * <li>a simple text dot. [TODO: Anything to be done here?]
 * <li>or just some stain...
 * </ul>
 *
 * @author Hervé Bitteur
 */
public class DotFactory
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(DotFactory.class);

    //~ Instance fields ----------------------------------------------------------------------------

    /** The related inter factory. */
    private final InterFactory interFactory;

    /** The related system. */
    private final SystemInfo system;

    private final SIGraph sig;

    /** Dot candidates. Sorted top down, then left to right. */
    private final List<Dot> dots = new ArrayList<>();

    /** Augmentation dots that the PDF draws. */
    private final List<Dot> drawnDots = new ArrayList<>();

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new DotFactory object.
     *
     * @param interFactory the mother factory
     * @param system       underlying system
     */
    public DotFactory (InterFactory interFactory,
                       SystemInfo system)
    {
        this.interFactory = interFactory;
        this.system = system;
        sig = system.getSig();
    }

    //~ Methods ------------------------------------------------------------------------------------

    //------------------//
    // buildRepeatPairs //
    //------------------//
    /**
     * Try to pair each repeat dot with another repeat dot, once all dot-repeat symbols
     * have been retrieved.
     */
    private void buildRepeatPairs ()
    {
        final List<Inter> repeatDots = sig.inters(Shape.REPEAT_DOT);
        Collections.sort(repeatDots, Inters.byAbscissa);

        for (int i = 0; i < repeatDots.size(); i++) {
            final RepeatDotInter dot = (RepeatDotInter) repeatDots.get(i);
            final Rectangle dotLuBox = dot.getDotLuBox(system, system.getProfile());
            final int xBreak = dotLuBox.x + dotLuBox.width;

            for (Inter inter : repeatDots.subList(i + 1, repeatDots.size())) {
                Rectangle otherBox = inter.getBounds();

                if (dotLuBox.intersects(otherBox)) {
                    RepeatDotInter other = (RepeatDotInter) inter;
                    logger.debug("Pair {} and {}", dot, other);
                    sig.addEdge(dot, other, new RepeatDotPairRelation());
                } else if (otherBox.x >= xBreak) {
                    break;
                }
            }
        }
    }

    //-----------------------------//
    // checkDistanceToConcreteLine //
    //-----------------------------//
    /**
     * Check that dot glyph is vertically distant from a staff line or a concrete ledger.
     * <p>
     * For a tablature, check is always OK.
     * <p>
     * For a standard staff (5) or for a OneLineStaff (1), distance to closest line or concrete
     * ledger is checked.
     * <p>
     * Some editions print the dot of a note on a ledger at the height of the ledger, beyond its
     * end, as in the left hand chords of Chopin's Winter Wind etude. A dot there is kept when it
     * is clearly one: round, not too small and evaluated with a high grade, which a piece of a
     * broken ledger or stem is not.
     *
     * @param eval  evaluation result
     * @param glyph the dot glyph to check
     * @param staff the closest staff
     * @return true if OK
     */
    private boolean checkDistanceToConcreteLine (Evaluation eval,
                                                 Glyph glyph,
                                                 Staff staff)
    {
        if (staff.isTablature()) {
            return true;
        }

        final Point2D center = glyph.getCenter2D();
        final double distance; // Specified in interline fraction

        if (staff.isOneLineStaff()) {
            final double dy = Math.abs(center.getY() - staff.getMidLine().yAt(center.getX()));
            distance = dy / staff.getSpecificInterline();
        } else {
            final double pitch = staff.pitchPositionOf(center);
            final double closestLinePitch = 2 * Math.rint(pitch / 2);

            if (Math.abs(pitch) <= staff.getLineCount()) {
                // Within staff height, check distance to staff lines
                distance = Math.abs(pitch - closestLinePitch) / 2;
            } else {
                // Outside staff height, look for concrete ledgers
                final LedgerInter ledger = staff.getConcreteLedgerNearby(center);

                if ((ledger == null) || (!overlapsAbscissa(ledger.getBounds(), glyph.getBounds())
                        && isClearDot(eval, glyph, staff))) {
                    if (glyph.isVip()) {
                        logger.info("VIP glyph#{} dot isolated OK", glyph.getId());
                    }

                    return true;
                }

                final double dy = Math.abs(center.getY() - ledger.getCenter2D().getY());
                distance = dy / staff.getSpecificInterline();
            }
        }

        if (distance >= constants.minDyFromLine.getValue()) {
            if (glyph.isVip()) {
                logger.info(
                        "VIP glyph#{} dot distance:{} OK",
                        glyph.getId(),
                        String.format("%.2f", distance));
            }

            return true;
        } else {
            if (glyph.isVip()) {
                logger.info(
                        "VIP glyph#{} dot distance:{} too close",
                        glyph.getId(),
                        String.format("%.2f", distance));
            }

            return false;
        }
    }

    //------------------//
    // checkRepeatPairs //
    //------------------//
    /**
     * Delete RepeatDotInter instances that are not paired.
     */
    private void checkRepeatPairs ()
    {
        final List<Inter> repeatDots = sig.inters(RepeatDotInter.class);

        for (Inter inter : repeatDots) {
            final RepeatDotInter dot = (RepeatDotInter) inter;

            // Check if the repeat dot has a sibling dot
            if (!sig.hasRelation(dot, RepeatDotPairRelation.class)) {
                if (dot.isVip() || logger.isDebugEnabled()) {
                    logger.info("Deleting repeat dot lacking sibling {}", dot);
                }

                dot.remove();
            }
        }
    }

    //-------------------//
    // checkStackRepeats //
    //-------------------//
    /**
     * Check left and right sides of every stack for (dot-based) repeat indication.
     * If quorum reached, discard all overlapping interpretations (such as augmentation dots).
     */
    private void checkStackRepeats ()
    {
        for (MeasureStack stack : system.getStacks()) {
            for (HorizontalSide side : HorizontalSide.values()) {
                final List<RepeatDotInter> repeatDots = new ArrayList<>();
                int virtualDotCount = 0; // Virtual dots inferred from StaffBarline shape

                for (Measure measure : stack.getMeasures()) {
                    final Part part = measure.getPart();
                    final PartBarline partBarline = measure.getPartBarlineOn(side);

                    if (partBarline == null) {
                        continue;
                    }

                    for (Staff staff : part.getStaves()) {
                        StaffBarlineInter staffBarline = partBarline.getStaffBarline(part, staff);
                        BarlineInter bar = (side == LEFT) ? staffBarline.getRightBar()
                                : staffBarline.getLeftBar();

                        if (bar != null) {
                            // Use bar members
                            Set<Relation> dRels = sig.getRelations(bar, RepeatDotBarRelation.class);

                            if (dRels.isEmpty()) {
                                continue;
                            }

                            for (Relation rel : dRels) {
                                RepeatDotInter dot = (RepeatDotInter) sig.getOppositeInter(
                                        bar,
                                        rel);
                                repeatDots.add(dot);
                                logger.debug("Repeat dot for {}", dot);
                            }
                        } else {
                            // Use StaffBarline shape
                            Shape shape = staffBarline.getShape();

                            if (side == LEFT) {
                                if ((shape == Shape.LEFT_REPEAT_SIGN)
                                        || (shape == Shape.BACK_TO_BACK_REPEAT_SIGN)) {
                                    virtualDotCount += 2;
                                }
                            } else {
                                if ((shape == Shape.RIGHT_REPEAT_SIGN)
                                        || (shape == Shape.BACK_TO_BACK_REPEAT_SIGN)) {
                                    virtualDotCount += 2;
                                }
                            }
                        }
                    }
                }

                int dotCount = repeatDots.size() + virtualDotCount;
                int staffCount = system.getStaves().size() - system.getTablatures().size();
                logger.trace("{} {} staves:{} dots:{}", stack, side, staffCount, dotCount);

                // In theory, we should have dotCount == 2 * staffCount
                // Let's simply use quorum of 50% to decide on true repeat indication
                if (dotCount >= staffCount) {
                    // It's a repeat side, delete inters that conflict with repeat dots
                    // This works for real dots only, not for virtual ones
                    List<Inter> toDelete = new ArrayList<>();

                    for (RepeatDotInter dot : repeatDots) {
                        Rectangle dotBox = dot.getBounds();

                        for (Inter inter : sig.vertexSet()) {
                            if ((inter == dot) || inter.isImplicit()) {
                                continue;
                            }

                            if (dotBox.intersects(inter.getBounds()) && dot.overlaps(inter)) {
                                toDelete.add(inter);
                            }
                        }
                    }

                    if (!toDelete.isEmpty()) {
                        for (Inter inter : toDelete) {
                            inter.remove();
                        }
                    }
                }
            }
        }
    }

    //-------------------//
    // filterMirrorHeads //
    //-------------------//
    /**
     * NO LONGER USED.
     * If the collection of (dot-related) heads contains mirrored heads, keep only the
     * head with longer duration
     *
     * @param heads the heads looked up near a candidate augmentation dot
     */
    private void filterMirrorHeads (List<Inter> heads)
    {
        if (heads.size() < 2) {
            return;
        }

        Collections.sort(heads, Inters.byId);

        boolean modified;

        do {
            modified = false;

            InterLoop:
            for (Inter inter : heads) {
                HeadInter head = (HeadInter) inter;
                Inter mirrorInter = head.getMirror();

                if ((mirrorInter != null) && heads.contains(mirrorInter)) {
                    HeadInter mirror = (HeadInter) mirrorInter;
                    Rational hDur = head.getChord().getDurationSansDotOrTuplet();
                    Rational mDur = mirror.getChord().getDurationSansDotOrTuplet();

                    switch (mDur.compareTo(hDur)) {
                        case -1 -> {
                            heads.remove(mirror);
                            modified = true;
                            break InterLoop;
                        }

                        case +1 -> {
                            heads.remove(head);
                            modified = true;
                            break InterLoop;
                        }

                        case 0 -> {
                            // Same duration (but we don't have flags yet!)
                            // Keep the one with lower ID
                            heads.remove(mirror);
                            modified = true;
                            break InterLoop;
                        }
                    }
                }
            }
        } while (modified);
    }

    //--------------------//
    // instantCheckRepeat //
    //--------------------//
    /**
     * Try to interpret the provided dot glyph as a repeat dot.
     * This method can be called during symbols step since barlines are already available.
     * <p>
     * For a dot properly located WRT barlines, this method creates an instance of RepeatDotInter
     * as well as a RepeatDotBarRelation between the inter and the related barline.
     *
     * @param dot the candidate dot
     */
    private void instantCheckRepeat (Dot dot)
    {
        // Sanity check on pitch
        final Rectangle dotBounds = dot.getBounds();
        final Point2D dotPt = GeoUtil.center2D(dotBounds);

        if (!RepeatDotInter.checkPitch(system, dotPt, system.getProfile())) {
            return;
        }

        // Allocate inter
        final Double pp = system.estimatedPitch(dotPt);
        if (pp == null) {
            return;
        }

        final double pitch = (pp > 0) ? 1 : (-1);
        final Glyph glyph = dot.getGlyph();
        final Staff staff = system.getClosestStaff(dotPt); // Staff is OK
        final RepeatDotInter repeat = new RepeatDotInter(glyph, 0.0, staff, pitch);

        // Check barline nearby
        final Link barLink = repeat.lookupBarLink(
                system,
                interFactory.getSystemBars(),
                system.getProfile());

        if (barLink == null) {
            return;
        }

        repeat.setGrade(Grades.intrinsicRatio * dot.getGrade());

        sig.addVertex(repeat);
        barLink.applyTo(repeat);

        if (dot.isVip()) {
            if (glyph != null) {
                logger.info("VIP Created {} from glyph#{}", repeat, glyph.getId());
            } else {
                int annId = dot.getAnnotationId();
                logger.info("VIP Created {} from annotation#{}", repeat, annId);
            }
        }
    }

    //----------------------//
    // instantCheckStaccato //
    //----------------------//
    /**
     * Try to interpret the provided glyph as a staccato sign related to note head.
     * This method can be called during symbols step, since only head-chords (not rest-chords) are
     * concerned and head-based chords are already available.
     *
     * @param dot the candidate dot
     */
    private void instantCheckStaccato (Dot dot)
    {
        final ProcessingSwitches switches = system.getSheet().getStub().getProcessingSwitches();
        if (!switches.getValue(ProcessingSwitch.articulations)) {
            return;
        }

        Glyph glyph = dot.getGlyph();

        if (glyph != null) {
            ArticulationInter.createValidAdded(
                    glyph,
                    Shape.STACCATO,
                    Grades.intrinsicRatio * dot.getGrade(),
                    system,
                    interFactory.getSystemHeadChords());
        }
    }

    //--------------------------//
    // addAugmentationCandidate //
    //--------------------------//
    /**
     * Record the provided dot-shaped glyph for the late augmentation checks only, with no
     * instant check as a repeat dot or a staccato dot.
     *
     * @param eval         evaluation result
     * @param glyph        underlying glyph
     * @param closestStaff staff closest to the dot
     */
    public void addAugmentationCandidate (Evaluation eval,
                                          Glyph glyph,
                                          Staff closestStaff)
    {
        if (checkDistanceToConcreteLine(eval, glyph, closestStaff)) {
            dots.add(new GlyphDot(eval, glyph));
        }
    }

    //------------------//
    // instantDotChecks //
    //------------------//
    /**
     * Run the various initial checks for the provided dot-shaped glyph.
     * <p>
     * All symbols may not be available yet, so only instant processing is launched on the dot (as
     * a repeat dot, as a staccato dot).
     * <p>
     * Whatever the role of a dot, it cannot be stuck (or too close) to a staff line or ledger.
     * <p>
     * The symbol is also saved as a dot candidate for later processing.
     *
     * @param eval         evaluation result
     * @param glyph        underlying glyph
     * @param closestStaff staff closest to the dot
     */
    public void instantDotChecks (Evaluation eval,
                                  Glyph glyph,
                                  Staff closestStaff)
    {
        // Discard glyph too close to staff line or ledger
        if (!checkDistanceToConcreteLine(eval, glyph, closestStaff)) {
            return;
        }

        // Simply record the candidate dot
        Dot dot = new GlyphDot(eval, glyph);
        dots.add(dot);

        // Run instant checks
        instantCheckRepeat(dot); // Repeat dot (relation between the two repeat dots is postponed)
        instantCheckStaccato(dot); // Staccato dot

        // We cannot run augmentation check since rest inters may not have been created yet
    }

    //------------//
    // isClearDot //
    //------------//
    /**
     * Whether a dot glyph is clearly a dot: well evaluated, round and not too small.
     */
    private static boolean isClearDot (Evaluation eval,
                                       Glyph glyph,
                                       Staff staff)
    {
        final Rectangle box = glyph.getBounds();
        final double minSize = constants.minClearDotSize.getValue() * staff.getSpecificInterline();
        final double ratio = (double) Math.max(box.width, box.height) / Math.min(
                box.width,
                box.height);

        return (eval.grade >= constants.minClearDotGrade.getValue()) && (box.width >= minSize)
                && (box.height >= minSize) && (ratio <= constants.maxClearDotRatio.getValue());
    }

    //------------------------//
    // lateAugmentationChecks //
    //------------------------//
    /**
     * Perform check for augmentation dots, once rests symbols have been retrieved.
     */
    private void lateAugmentationChecks ()
    {
        // Phase #0: Drawn columns of dots, one dot for each head of a chord
        final Set<Dot> linked = linkDrawnColumns();

        // Phase #1: Tests for note augmentation dots
        for (Dot dot : dots) {
            if (!linked.contains(dot)) {
                lateNoteAugmentationCheck(dot);
            }
        }

        // Collect all (first) augmentation dots found so far in this system
        List<Inter> systemFirsts = sig.inters(Shape.AUGMENTATION_DOT);
        Collections.sort(systemFirsts, Inters.byAbscissa);

        // Phase #2: Tests for dot augmentation dots (double dots)
        for (Dot dot : dots) {
            lateDotAugmentationCheck(dot, systemFirsts);
        }
    }

    //------------------//
    // linkDrawnColumns //
    //------------------//
    /**
     * Link the augmentation dots a vector PDF draws in a column, with one dot for each head of
     * the chord on their left, where these dots cannot be linked one by one.
     * <p>
     * The dots of a lower voice may stand below the lines of their heads, rather than above
     * (Chopin's Prelude op. 28 no. 15, page 1). Then two dots are found for the same head.
     * <br>
     * The dots may also stand far from the heads (Dvorak's Dumka, page 10).
     *
     * @return the dots linked
     */
    private Set<Dot> linkDrawnColumns ()
    {
        final Set<Dot> linked = new LinkedHashSet<>();
        final List<Dot> drawn = drawnDots;
        drawn.clear();

        for (Dot dot : dots) {
            if ((dot.getGlyph() != null) && (VectorChecker.isDrawn(
                    system.getSheet(),
                    new AugmentationDotInter(dot.getGlyph(), 1.0)) || isPlainColumnDot(dot))) {
                drawn.add(dot);
            }
        }

        if (drawn.isEmpty()) {
            return linked;
        }

        // A dot crossed by a tie may have given several overlapping pieces: use the largest one
        final List<Dot> pieces = new ArrayList<>(drawn);
        drawn.removeIf(
                dot -> pieces.stream().anyMatch(
                        other -> (other != dot) && other.getBounds().intersects(dot.getBounds())
                                && isLarger(other, dot, pieces)));

        final List<Inter> chords = new ArrayList<>(interFactory.getSystemHeadChords());

        for (Inter inter : chords) {
            final HeadChordInter chord = (HeadChordInter) inter;
            final List<Dot> column = drawnColumn(chord, drawn, chords);

            if (!column.isEmpty() && Collections.disjoint(column, linked)) {
                linkColumn(chord, column);

                for (Dot piece : pieces) {
                    if (column.stream().anyMatch(
                            dot -> dot.getBounds().intersects(piece.getBounds()))) {
                        linked.add(piece);
                    }
                }
            }
        }

        return linked;
    }

    //------------------//
    // isPlainColumnDot //
    //------------------//
    /**
     * Tell whether a dot is drawn with a character which can also be a staccato, as the fonts of
     * Finale do, and has no head right above or below.
     */
    private boolean isPlainColumnDot (Dot dot)
    {
        final Point center = GeoUtil.center(dot.getBounds());

        if (!VectorChecker.isPlainDot(system.getSheet(), center)) {
            return false;
        }

        final int maxDy = 4 * system.getSheet().getInterline();

        for (Inter chord : interFactory.getSystemHeadChords()) {
            for (Inter head : ((HeadChordInter) chord).getNotes()) {
                final Rectangle box = head.getBounds();

                if ((center.x >= box.x) && (center.x <= (box.x + box.width)) && (Math.abs(
                        head.getCenter().y - center.y) <= maxDy)) {
                    return false;
                }
            }
        }

        return true;
    }

    //----------//
    // isLarger //
    //----------//
    /**
     * Tell whether a dot is larger than another one, the first one in the list if they are equal.
     */
    private static boolean isLarger (Dot one,
                                     Dot two,
                                     List<Dot> list)
    {
        final Rectangle b1 = one.getBounds();
        final Rectangle b2 = two.getBounds();
        final int diff = (b1.width * b1.height) - (b2.width * b2.height);

        return (diff > 0) || ((diff == 0) && (list.indexOf(one) < list.indexOf(two)));
    }

    //-------------//
    // drawnColumn //
    //-------------//
    /**
     * Report the column of drawn dots right of a chord, if it has exactly one dot for each head
     * and if some dot is set lower or further than a plain augmentation dot.
     *
     * @param chord  the chord to check
     * @param drawn  the augmentation dots drawn in the system
     * @param chords the head chords of the system
     * @return the dots, top down, or an empty list
     */
    private List<Dot> drawnColumn (HeadChordInter chord,
                                   List<Dot> drawn,
                                   List<Inter> chords)
    {
        final Scale scale = system.getSheet().getScale();
        final int maxDx = scale.toPixels(constants.maxColumnDx);
        final int maxDy = scale.toPixels(constants.maxColumnDy);
        final int levelDy = scale.toPixels(constants.maxLevelDy);
        final List<Dot> column = matchedColumn(chord, drawn);

        if (column.isEmpty()) {
            return column;
        }

        final List<Inter> heads = new ArrayList<>(chord.getNotes());
        Collections.sort(heads, Inters.byCenterOrdinate);

        final int dotX = column.stream().mapToInt(dot -> GeoUtil.center(dot.getBounds()).x).min()
                .getAsInt();
        final int right = heads.stream().mapToInt(
                head -> head.getBounds().x + head.getBounds().width).max().getAsInt();
        final int reach = scale.toPixels(
                AugmentationRelation.getXOutGapMaximum(system.getProfile()));
        boolean special = (dotX - right) >= reach;

        for (int i = 0; i < heads.size(); i++) {
            special |= (GeoUtil.center(column.get(i).getBounds()).y - heads.get(i)
                    .getCenter().y) > levelDy;
        }

        if (!special) {
            return Collections.emptyList(); // These dots can be linked one by one
        }

        // No head of another chord can claim one of these dots
        for (Inter inter : chords) {
            if (inter == chord) {
                continue;
            }

            for (Inter head : ((HeadChordInter) inter).getNotes()) {
                final Rectangle box = head.getBounds();

                if (heads.contains(head.getMirror()) || (box.x >= dotX) || ((box.x + box.width)
                        < (dotX - maxDx))) {
                    continue;
                }

                for (Dot dot : column) {
                    if (Math.abs(head.getCenter().y - GeoUtil.center(dot.getBounds()).y) <= maxDy) {
                        return Collections.emptyList();
                    }
                }
            }
        }

        return column;
    }

    //---------------//
    // matchedColumn //
    //---------------//
    /**
     * Report the closest column of drawn dots right of a chord, if it has exactly one dot for
     * each head, in the same order.
     *
     * @param chord the chord to check
     * @param drawn the augmentation dots drawn in the system
     * @return the dots, top down, or an empty list
     */
    private List<Dot> matchedColumn (HeadChordInter chord,
                                     List<Dot> drawn)
    {
        final Scale scale = system.getSheet().getScale();
        final int maxDx = scale.toPixels(constants.maxColumnDx);
        final int maxDy = scale.toPixels(constants.maxColumnDy);
        final int levelDy = scale.toPixels(constants.maxLevelDy);
        final List<Inter> heads = new ArrayList<>(chord.getNotes());
        Collections.sort(heads, Inters.byCenterOrdinate);

        if (heads.isEmpty()) {
            return Collections.emptyList();
        }

        int right = 0;

        for (Inter head : heads) {
            right = Math.max(right, head.getBounds().x + head.getBounds().width);
        }

        final int top = heads.get(0).getCenter().y - maxDy;
        final int bottom = heads.get(heads.size() - 1).getCenter().y + maxDy;
        final List<Dot> column = new ArrayList<>();
        int left = Integer.MAX_VALUE;

        // The closest dots on right
        for (Dot dot : drawn) {
            final Point pt = GeoUtil.center(dot.getBounds());

            if ((pt.x > right) && (pt.x <= (right + maxDx)) && (pt.y >= top) && (pt.y <= bottom)) {
                left = Math.min(left, pt.x);
                column.add(dot);
            }
        }

        final int dotX = left;
        column.removeIf(dot -> (GeoUtil.center(dot.getBounds()).x - dotX) > levelDy);

        if (column.size() != heads.size()) {
            return Collections.emptyList();
        }

        column.sort(Comparator.comparingInt(dot -> dot.getBounds().y));

        for (int i = 0; i < heads.size(); i++) {
            final int dy = GeoUtil.center(column.get(i).getBounds()).y - heads.get(i)
                    .getCenter().y;

            if (Math.abs(dy) > maxDy) {
                return Collections.emptyList();
            }
        }

        return column;
    }

    //--------------//
    // hasOwnColumn //
    //--------------//
    /**
     * Tell whether the chord of a head has a column of drawn dots, one for each of its heads
     * (Beethoven's Sonate pathetique, bar 3).
     */
    private boolean hasOwnColumn (Inter note)
    {
        return (note.getEnsemble() instanceof HeadChordInter chord) && !matchedColumn(
                chord,
                drawnDots).isEmpty();
    }

    //------------//
    // linkColumn //
    //------------//
    /**
     * Link each dot of a column to the head of same rank in a chord.
     *
     * @param chord  the chord
     * @param column its dots, top down, as many as heads
     */
    private void linkColumn (HeadChordInter chord,
                             List<Dot> column)
    {
        final List<Inter> heads = new ArrayList<>(chord.getNotes());
        Collections.sort(heads, Inters.byCenterOrdinate);

        final int profile = system.getProfile();

        for (int i = 0; i < heads.size(); i++) {
            final Dot dot = column.get(i);
            final Inter head = heads.get(i);
            final AugmentationDotInter aug = new AugmentationDotInter(
                    dot.getGlyph(),
                    Grades.intrinsicRatio * dot.getGrade());

            // The actual distance says nothing here, so let's use the one of a plain dot
            final AugmentationRelation rel = new AugmentationRelation();
            rel.setOutGaps(AugmentationRelation.getXOutGapMinimum(profile).getValue(), 0, profile);

            sig.addVertex(aug);
            aug.setStaff(head.getStaff());

            for (Link link : aug.sharedHeadLinks(new Link(head, rel, true), system)) {
                link.applyTo(aug);
            }
        }
    }

    //--------------------------//
    // lateDotAugmentationCheck //
    //--------------------------//
    /**
     * Try to interpret the glyph as a second augmentation dot, composing a double dot.
     * <p>
     * Candidates are dots left over (too far from note/rest) as well as some dots already
     * recognized as (single) dots.
     *
     * @param dot          a candidate for augmentation dot
     * @param systemFirsts all (first) augmentation dots recognized during phase #1
     */
    private void lateDotAugmentationCheck (Dot dot,
                                           List<Inter> systemFirsts)
    {
        if (dot.isVip()) {
            logger.info("VIP lateDotAugmentationCheck for {}", dot);
        }

        final double grade = Grades.intrinsicRatio * dot.getGrade();
        final Glyph glyph = dot.getGlyph();
        final AugmentationDotInter second = new AugmentationDotInter(glyph, grade);
        final Link bestDotLink = Link.bestOf(
                second.lookupDotLinks(systemFirsts, system, system.getProfile()));

        if (bestDotLink != null) {
            sig.addVertex(second);
            sig.removeAllEdges(sig.getRelations(second, AugmentationRelation.class));
            bestDotLink.applyTo(second);
        }
    }

    //---------------//
    // lateDotChecks //
    //---------------//
    /**
     * Launch all processing that can take place only after all symbols interpretations
     * have been retrieved for the system.
     */
    public void lateDotChecks ()
    {
        // Augmentation dots a vector PDF draws where the image analysis found no dot
        final List<Rectangle> known = new ArrayList<>();
        dots.forEach(dot -> known.add(dot.getBounds()));

        for (Glyph glyph : VectorChecker.missedGlyphs(system, Shape.AUGMENTATION_DOT, known)) {
            dots.add(new GlyphDot(new Evaluation(Shape.AUGMENTATION_DOT, 1.0), glyph));
        }

        Collections.sort(dots, Dot.byAbscissa);

        // Run all late checks
        lateAugmentationChecks(); // Note-Dot and Note-Dot-Dot configurations
        lateRepeatChecks(); // Dot as part of stack repeat (to say the last word)
    }

    //---------------------------//
    // lateNoteAugmentationCheck //
    //---------------------------//
    /**
     * Try to interpret the glyph as an augmentation dot.
     * <p>
     * An augmentation dot can relate to a note or a rest, therefore this method can be called only
     * after all notes and rests interpretations have been retrieved, and rests are retrieved during
     * symbols step.
     *
     * @param dot a candidate for augmentation dot
     */
    private void lateNoteAugmentationCheck (Dot dot)
    {
        if (dot.isVip()) {
            logger.info("VIP lateNoteAugmentationCheck for {}", dot);
        }

        final double grade = Grades.intrinsicRatio * dot.getGrade();
        final Glyph glyph = dot.getGlyph();
        final AugmentationDotInter aug = new AugmentationDotInter(glyph, grade);

        final int profile = system.getProfile();
        List<Link> links = lookupNoteLinks(aug, profile);

        if (VectorChecker.isDrawn(system.getSheet(), aug)) {
            if (links.isEmpty()) {
                // The PDF draws an augmentation dot there, set further off its note than usual:
                // a full space above a head in the next space, or after a displaced head
                links = lookupNoteLinks(aug, profile + 1);
            }

            // Or set in one column with the dots of other voices, past their heads
            final Link link = aug.lookupColumnHeadLink(interFactory.getSystemHeadChords(), system);

            if ((link != null) && (links.isEmpty() || (isLevelOnly(link, links.get(0))
                    && hasOtherDot(links.get(0).partner, aug)
                    && !hasOwnColumn(links.get(0).partner)))) {
                links = new ArrayList<>(aug.sharedHeadLinks(link, system));
            }
        }

        if (!links.isEmpty()) {
            sig.addVertex(aug);
            aug.setStaff(links.get(0).partner.getStaff());

            for (Link link : links) {
                link.applyTo(aug);
            }
        }
    }

    //-------------//
    // hasOtherDot //
    //-------------//
    /**
     * Tell whether another dot, not yet linked, stands in the column of a dot and within reach
     * of a head.
     * <p>
     * A single dot goes to the closest head, even if it is level with the head of another voice.
     *
     * @param head the head to check
     * @param aug  the dot which could augment the head
     * @return true if so
     */
    private boolean hasOtherDot (Inter head,
                                 AugmentationDotInter aug)
    {
        final Scale scale = system.getSheet().getScale();
        final Point center = aug.getCenter();
        final int maxDx = scale.toPixels(constants.maxLevelDy);
        final int maxDy = scale.toPixels(
                AugmentationRelation.getYGapMaximum(system.getProfile()));
        final List<Inter> linked = sig.inters(Shape.AUGMENTATION_DOT);

        for (Dot dot : dots) {
            final Rectangle box = dot.getBounds();
            final Point dotCenter = GeoUtil.center(box);

            if ((Math.abs(dotCenter.x - center.x) <= maxDx) //
                    && (Math.abs(dotCenter.y - head.getCenter().y) <= maxDy)
                    && !box.intersects(aug.getBounds())
                    && linked.stream().noneMatch(other -> other.getBounds().intersects(box))) {
                return true;
            }
        }

        return false;
    }

    //-------------//
    // isLevelOnly //
    //-------------//
    /**
     * Tell whether a dot is level with the head of a link, and not with the one of another link.
     *
     * @param link  the link to check
     * @param other the other link
     * @return true if so
     */
    private static boolean isLevelOnly (Link link,
                                        Link other)
    {
        final double maxDy = constants.maxLevelDy.getValue();

        return (((AugmentationRelation) link.relation).getDy() <= maxDy)
                && (((AugmentationRelation) other.relation).getDy() > maxDy);
    }

    //-----------------//
    // lookupNoteLinks //
    //-----------------//
    /**
     * Look for the head (and the heads sharing it) or the rest an augmentation dot may augment.
     *
     * @param aug     the candidate augmentation dot
     * @param profile the level of leniency
     * @return the links found, perhaps empty
     */
    private List<Link> lookupNoteLinks (AugmentationDotInter aug,
                                        int profile)
    {
        final List<Link> links = new ArrayList<>();
        final Link headLink = aug.lookupHeadLink(
                interFactory.getSystemHeadChords(),
                system,
                profile);

        if ((headLink != null) && !isStaccatoOverHead(aug, headLink.partner)) {
            links.addAll(aug.sharedHeadLinks(headLink, system));
        }

        for (Link link : aug.lookupRestLinks(interFactory.getSystemRests(), system, profile)) {
            if (!isStaccatoOverHead(aug, link.partner)) {
                links.add(link);
            }
        }

        return links;
    }

    //--------------------//
    // isStaccatoOverHead //
    //--------------------//
    /**
     * Tell whether a dot, far right of the note or rest it would augment, lies right over or
     * under another head: it is a staccato of that head, not an augmentation dot.
     * <p>
     * A vector PDF tells the drawn symbol apart, a scan does not: Debussy's second Arabesque bar 3
     * on a scan read the staccato on a beamed eighth as a dot of the sixteenth before it.
     *
     * @param aug  the candidate augmentation dot
     * @param target the head or rest the dot would augment
     * @return true if so
     */
    private boolean isStaccatoOverHead (AugmentationDotInter aug,
                                        Inter target)
    {
        if (VectorChecker.isDrawn(system.getSheet(), aug)) {
            return false; // The PDF draws an augmentation dot there
        }

        final Rectangle box = aug.getBounds();
        final Rectangle hb = target.getBounds();
        final double interline = system.getSheet().getScale().getInterline();

        if ((box.x - (hb.x + hb.width)) <= (constants.maxDotGapOverHead.getValue() * interline)) {
            return false;
        }

        final double cx = box.getCenterX();
        final double maxDy = constants.maxStaccatoDyToHead.getValue() * interline;

        for (Inter inter : interFactory.getSystemHeads()) {
            if ((inter == target) || inter.isRemoved()) {
                continue;
            }

            final Rectangle ob = inter.getBounds();

            if ((cx >= ob.x) && (cx <= (ob.x + ob.width))) {
                final int dy = Math.max(ob.y - (box.y + box.height), box.y - (ob.y + ob.height));

                if (dy <= maxDy) {
                    if (aug.isVip()) {
                        logger.info("VIP {} is a staccato over {}", aug, inter);
                    }

                    return true;
                }
            }
        }

        return false;
    }

    //------------------//
    // lateRepeatChecks //
    //------------------//
    private void lateRepeatChecks ()
    {
        // Try to establish a relation between the two repeat dots of a barline
        buildRepeatPairs();

        // Purge non-paired repeat dots
        checkRepeatPairs();

        // Assign repeats per stack
        checkStackRepeats();
    }

    //------------------//
    // overlapsAbscissa //
    //------------------//
    /**
     * Whether two boxes share some abscissa.
     */
    private static boolean overlapsAbscissa (Rectangle a,
                                             Rectangle b)
    {
        return (a.x < (b.x + b.width)) && (b.x < (a.x + a.width));
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Scale.Fraction maxColumnDx = new Scale.Fraction(
                3.0,
                "Maximum distance between a chord and its column of drawn dots");

        private final Scale.Fraction maxColumnDy = new Scale.Fraction(
                0.7,
                "Maximum vertical distance between a head and its dot in a drawn column");

        private final Scale.Fraction maxLevelDy = new Scale.Fraction(
                0.25,
                "Maximum vertical gap for a dot level with a head");

        private final Scale.Fraction minDyFromLine = new Scale.Fraction(
                0.3,
                "Minimum vertical distance between dot center and staff line/ledger");

        private final Constant.Ratio minClearDotGrade = new Constant.Ratio(
                0.95,
                "Minimum grade for a dot beyond the end of a ledger");

        private final Scale.Fraction minClearDotSize = new Scale.Fraction(
                0.35,
                "Minimum width and height for a dot beyond the end of a ledger");

        private final Constant.Ratio maxClearDotRatio = new Constant.Ratio(
                1.25,
                "Maximum ratio between sides of a dot beyond the end of a ledger");

        private final Constant.Ratio maxDotGapOverHead = new Constant.Ratio(
                0.7,
                "Maximum gap (in interline) from head to its augmentation dot over another head");

        private final Constant.Ratio maxStaccatoDyToHead = new Constant.Ratio(
                1.0,
                "Maximum vertical gap (in interline) from a staccato to the head it stands on");
    }

    //-----//
    // Dot //
    //-----//
    /**
     * Remember a dot candidate, for late processing.
     */
    private abstract static class Dot
    {
        /**
         * Sorting dots by left abscissa.
         */
        public static final Comparator<Dot> byAbscissa = (Dot d1,
                                                          Dot d2) -> {
            return Integer.compare(d1.getBounds().x, d2.getBounds().x);
        };

        public abstract int getAnnotationId ();

        public abstract Rectangle getBounds ();

        public abstract Glyph getGlyph ();

        public abstract double getGrade ();

        public abstract OmrShape getOmrShape ();

        public abstract boolean isVip ();
    }

    //----------//
    // GlyphDot //
    //----------//
    /**
     * Glyph-based dot.
     */
    private static class GlyphDot
            extends Dot
    {
        private final Glyph glyph; // Underlying glyph

        private final Evaluation eval; // Evaluation result

        GlyphDot (Evaluation eval,
                  Glyph glyph)
        {
            this.eval = eval;
            this.glyph = glyph;
        }

        @Override
        public int getAnnotationId ()
        {
            return 0;
        }

        @Override
        public Rectangle getBounds ()
        {
            return glyph.getBounds();
        }

        @Override
        public Glyph getGlyph ()
        {
            return glyph;
        }

        @Override
        public double getGrade ()
        {
            return eval.grade;
        }

        @Override
        public OmrShape getOmrShape ()
        {
            return null;
        }

        @Override
        public boolean isVip ()
        {
            return glyph.isVip();
        }

        @Override
        public String toString ()
        {
            StringBuilder sb = new StringBuilder("GlyphDot{");
            sb.append("glyph#").append(glyph.getId());
            sb.append(" ").append(getBounds());
            sb.append(" ").append(eval);
            sb.append("}");

            return sb.toString();
        }
    }
}
