//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                 B r e a k T i e F i n d e r                                    //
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
package org.audiveris.omr.sheet.curve;

import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.score.Page;
import org.audiveris.omr.sheet.Part;
import org.audiveris.omr.sheet.Picture;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.curve.TieFinder.Columns;
import org.audiveris.omr.sheet.curve.TieFinder.State;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AlterInter;
import org.audiveris.omr.sig.inter.AugmentationDotInter;
import org.audiveris.omr.sig.inter.ClefInter;
import org.audiveris.omr.sig.inter.HeadChordInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.LedgerInter;
import org.audiveris.omr.sig.inter.SlurInter;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.sig.relation.SlurHeadRelation;
import org.audiveris.omr.util.HorizontalSide;
import static org.audiveris.omr.util.HorizontalSide.LEFT;
import static org.audiveris.omr.util.HorizontalSide.RIGHT;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ij.process.ByteProcessor;

import java.awt.Rectangle;
import java.awt.geom.CubicCurve2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Class <code>BreakTieFinder</code> looks for the ties cut by the end of a system.
 * <p>
 * Such a tie is drawn as two short arcs: one from the last head of a system to the end of its
 * staff, one from the header of the next system to the first head. These arcs may be shorter than
 * an interline, too short to be told from noise by the slurs builder, and one arc without the
 * other is dropped. The note is then played again.
 * <p>
 * Between the last and the first heads of one pitch in a staff, the two arcs are searched together,
 * and must both be there, on the same side of the heads. An arc is symmetric, and stops at both
 * ends, unlike a piece of a longer slur.
 */
public class BreakTieFinder
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(BreakTieFinder.class);

    /** Exponents of the arc: 2 for a parabola, 3 for a flatter middle. */
    private static final int[] EXPONENTS = { 2, 3 };

    //~ Instance fields ----------------------------------------------------------------------------

    private final Sheet sheet;

    private ByteProcessor buffer;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new <code>BreakTieFinder</code> object.
     *
     * @param sheet the sheet to process
     */
    public BreakTieFinder (Sheet sheet)
    {
        this.sheet = sheet;
    }

    //~ Methods ------------------------------------------------------------------------------------

    //---------//
    // process //
    //---------//
    /**
     * Look for missed ties between the systems of each page of the sheet.
     */
    public void process ()
    {
        buffer = sheet.getPicture().getSource(Picture.SourceKey.BINARY);

        if (buffer == null) {
            return;
        }

        for (Page page : sheet.getPages()) {
            for (SystemInfo system : page.getSystems()) {
                for (Part part : system.getParts()) {
                    final Part prevPart = part.getPrecedingInPage();

                    if ((prevPart == null) || (prevPart.getStaves().size() != part.getStaves()
                            .size())) {
                        continue;
                    }

                    for (int i = 0; i < part.getStaves().size(); i++) {
                        final Staff staff = part.getStaves().get(i);
                        final Staff prevStaff = prevPart.getStaves().get(i);

                        if (!staff.isTablature() && !prevStaff.isTablature()) {
                            processStaves(prevStaff, staff);
                        }
                    }
                }
            }
        }
    }

    //---------------//
    // processStaves //
    //---------------//
    private void processStaves (Staff prevStaff,
                                Staff staff)
    {
        final List<HeadInter> lefts = headsAtBreak(prevStaff, RIGHT);
        final List<HeadInter> rights = headsAtBreak(staff, LEFT);

        for (HeadInter left : lefts) {
            for (HeadInter right : rights) {
                if ((right.getIntegerPitch() != left.getIntegerPitch()) //
                        || (right.getOctave() != left.getOctave()) //
                        || (right.getStep() != left.getStep()) //
                        || isTied(left, LEFT, right) || isTied(right, RIGHT, left)) {
                    continue;
                }

                for (int dir : new int[] { -1, 1 }) {
                    final CubicCurve2D first = findArc(prevStaff, left, RIGHT, dir);
                    final CubicCurve2D second = (first == null) ? null
                            : findArc(staff, right, LEFT, dir);

                    if ((second != null) && isWideEnough(prevStaff, first, second)
                            && !isTaken(first, left) && !isTaken(second, right)) {
                        final SlurInter prevSlur = addSlur(first, dir, left, LEFT);
                        final SlurInter slur = addSlur(second, dir, right, RIGHT);
                        slur.checkCrossTie(prevSlur);

                        if (slur.isTie()) {
                            slur.setExtension(LEFT, prevSlur);
                            prevSlur.setExtension(RIGHT, slur);
                            logger.info("Tie found from {} to next system {}", left, right);
                        } else {
                            prevSlur.remove();
                            slur.remove();
                        }

                        break;
                    }
                }
            }
        }
    }

    //---------//
    // addSlur //
    //---------//
    private SlurInter addSlur (CubicCurve2D curve,
                               int dir,
                               HeadInter head,
                               HorizontalSide side)
    {
        final SIGraph sig = head.getSig();
        final SlurInter slur = new SlurInter(curve, dir < 0, constants.tieGrade.getValue());
        slur.setStaff(head.getStaff());
        sig.addVertex(slur);
        sig.addEdge(slur, head, new SlurHeadRelation(side));

        return slur;
    }

    //---------//
    // findArc //
    //---------//
    /**
     * Fit an arc between a head and the system break to the ink of the image.
     *
     * @param staff the containing staff
     * @param head  the head
     * @param side  the side of the system break with respect to the head
     * @param dir   -1 for an arc above, 1 for an arc below
     * @return the curve of the best arc, or null if none
     */
    private CubicCurve2D findArc (Staff staff,
                                  HeadInter head,
                                  HorizontalSide side,
                                  int dir)
    {
        final int il = staff.getSpecificInterline();
        final int sign = (side == RIGHT) ? 1 : -1;
        final Rectangle hb = head.getBounds();
        final int xHead = (side == RIGHT) ? (hb.x + hb.width) : (hb.x - 1);
        final double yHead = hb.y + (hb.height / 2.0);
        final int xBreak = (side == RIGHT) ? (staff.getAbscissa(RIGHT) + il)
                : (staff.getHeaderStop() - il);
        final int maxReach = Math.min(
                (int) Math.rint(constants.maxReach.getValue() * il),
                sign * (xBreak - xHead));
        final int minWidth = (int) Math.rint(constants.minWidth.getValue() * il);
        final int minStart = (int) Math.rint(constants.minHeadGap.getValue() * il);
        final Rectangle cb = head.getChord().getBounds();
        final int beside = (side == RIGHT) ? ((cb.x + cb.width) - (hb.x + hb.width))
                : (hb.x - cb.x); // Another head of the chord may lie between head and arc
        final int maxStart = Math.max(0, Math.min(beside, 2 * il)) + (int) Math.rint(
                constants.maxHeadGap.getValue() * il);
        final int minOffset = (int) Math.rint(constants.minEndOffset.getValue() * il);
        final int maxOffset = (int) Math.rint(constants.maxEndOffset.getValue() * il);
        final int minSagitta = Math.max(2, (int) Math.rint(constants.minSagitta.getValue() * il));
        final int maxSagitta = (int) Math.rint(constants.maxSagitta.getValue() * il);
        final int clear = (int) Math.rint(constants.clearLength.getValue() * il);

        if (maxReach < (minStart + minWidth)) {
            return null;
        }

        final int reach = 2 + maxOffset + maxSagitta + il;
        final int x0 = xHead + (sign * maxReach);
        final Rectangle area = new Rectangle(
                Math.min(xHead, x0) - il,
                (int) Math.floor(yHead) - reach,
                Math.abs(x0 - xHead) + (2 * il) + 1,
                (2 * reach) + 1);
        final Columns columns = new Columns(
                buffer,
                staff,
                il,
                area,
                signsIn(area, head),
                constants.minHitLength.getValue());
        CubicCurve2D best = null;
        double bestScore = 0;

        for (int start = minStart; start <= maxStart; start += 2) {
            for (int stop = start + minWidth; stop <= maxReach; stop += 2) {
                final int x1 = Math.min(xHead + (sign * start), xHead + (sign * stop));
                final int x2 = Math.max(xHead + (sign * start), xHead + (sign * stop));
                final int width = x2 - x1 + 1;
                final int topSagitta = Math.min(
                        maxSagitta,
                        (int) Math.rint(constants.maxSlope.getValue() * width));

                for (int exponent : EXPONENTS) {
                    final double[] shape = TieFinder.shapeOf(width, exponent);

                    for (int offset = minOffset; offset <= maxOffset; offset++) {
                        final double y = yHead + (dir * offset);

                        for (int sagitta = minSagitta; sagitta <= topSagitta; sagitta++) {
                            // Among good scores, a wider arc is preferred
                            final double raw = columns.score(x1, y, y, dir * sagitta, shape);
                            final double score = (raw <= 0) ? 0 : (raw * width);

                            if ((score > bestScore) && isClear(columns, x1, x2, y, clear)) {
                                bestScore = score;
                                best = TieFinder.curveOf(x1, y, x2, y, dir * sagitta);
                            }
                        }
                    }
                }
            }
        }

        return best;
    }

    //--------------//
    // headsAtBreak //
    //--------------//
    /**
     * Report the heads that may be tied across the system break: for each pitch, the last (or
     * first) head in staff, provided that it belongs to the last (or first) chords.
     */
    private List<HeadInter> headsAtBreak (Staff staff,
                                          HorizontalSide side)
    {
        final int sign = (side == RIGHT) ? 1 : -1;
        final List<HeadInter> heads = new ArrayList<>();
        int xMost = Integer.MIN_VALUE;

        for (Inter inter : staff.getSystem().getSig().inters(HeadInter.class)) {
            final HeadInter head = (HeadInter) inter;

            if ((head.getStaff() == staff) && !head.getShape().isSmallHead()
                    && (head.getChord() instanceof HeadChordInter)) {
                heads.add(head);
                xMost = Math.max(xMost, sign * head.getCenter().x);
            }
        }

        final int maxDx = (int) Math.rint(
                constants.maxChordDx.getValue() * staff.getSpecificInterline());
        final int last = xMost;
        heads.removeIf(h -> (last - (sign * h.getCenter().x)) > maxDx);

        // A shared head is considered once
        heads.removeIf(h -> (h.getMirror() != null) && heads.contains(h.getMirror()) //
                && (h.getId() > h.getMirror().getId()));

        return heads;
    }

    //---------//
    // isClear //
    //---------//
    /**
     * Check that an arc stops at both ends, rather than being a piece of a longer curve.
     */
    private static boolean isClear (Columns columns,
                                    int x1,
                                    int x2,
                                    double y,
                                    int clear)
    {
        for (int sign : new int[] { -1, 1 }) {
            final int x = (sign < 0) ? x1 : x2;

            for (int dy = -clear; dy <= clear; dy++) {
                if (columns.stateAt(x + (sign * clear), (int) Math.rint(y) + dy) == State.INK) {
                    return false;
                }
            }
        }

        return true;
    }

    //---------//
    // isTaken //
    //---------//
    /**
     * Tell whether an arc is half of the tie of another head, typically in the same chord.
     * A slur with no counterpart in the other system does not count, it may be linked to the wrong
     * head.
     */
    private static boolean isTaken (CubicCurve2D arc,
                                    HeadInter head)
    {
        final double maxDy = constants.maxSameArcDy.getValue() * head.getStaff()
                .getSpecificInterline();

        for (Inter inter : head.getSig().inters(SlurInter.class)) {
            final SlurInter slur = (SlurInter) inter;
            final CubicCurve2D curve = slur.getCurve();

            if ((curve == null) || !isWholeTie(slur)) {
                continue;
            }

            final double x1 = Math.max(arc.getX1(), curve.getX1());
            final double x2 = Math.min(arc.getX2(), curve.getX2());
            final double width = Math.min(
                    arc.getX2() - arc.getX1(),
                    curve.getX2() - curve.getX1());

            if (((x2 - x1) >= (0.5 * width)) && (Math.abs(
                    ordinateAt(arc, (x1 + x2) / 2) - ordinateAt(curve, (x1 + x2) / 2)) <= maxDy)) {
                return true;
            }
        }

        return false;
    }

    //------------//
    // isWholeTie //
    //------------//
    /**
     * Tell whether a slur joins, with its counterpart in the other system, two heads of the same
     * pitch.
     */
    private static boolean isWholeTie (SlurInter slur)
    {
        final SlurInter next = slur.getExtension(RIGHT);
        final SlurInter prev = slur.getExtension(LEFT);
        final HeadInter h1 = (prev != null) ? prev.getHead(LEFT) : slur.getHead(LEFT);
        final HeadInter h2 = (next != null) ? next.getHead(RIGHT) : slur.getHead(RIGHT);

        return ((next != null) || (prev != null)) && (h1 != null) && (h2 != null) //
                && (h1.getStep() == h2.getStep()) && (h1.getOctave() == h2.getOctave());
    }

    //------------//
    // ordinateAt //
    //------------//
    /**
     * Report the ordinate of a left to right curve at the provided abscissa.
     */
    private static double ordinateAt (CubicCurve2D c,
                                      double x)
    {
        double t1 = 0;
        double t2 = 1;

        for (int i = 0; i < 20; i++) {
            final double t = (t1 + t2) / 2;

            if (valueAt(c.getX1(), c.getCtrlX1(), c.getCtrlX2(), c.getX2(), t) < x) {
                t1 = t;
            } else {
                t2 = t;
            }
        }

        return valueAt(c.getY1(), c.getCtrlY1(), c.getCtrlY2(), c.getY2(), t1);
    }

    //---------//
    // valueAt //
    //---------//
    private static double valueAt (double p0,
                                   double p1,
                                   double p2,
                                   double p3,
                                   double t)
    {
        final double u = 1 - t;

        return (u * u * u * p0) + (3 * u * u * t * p1) + (3 * u * t * t * p2) + (t * t * t * p3);
    }

    //--------//
    // isTied //
    //--------//
    /**
     * Tell whether a head is already tied to a head of the other system.
     *
     * @param head  the head to check
     * @param side  the side of its slur where the head is
     * @param other the head in the other system
     */
    private static boolean isTied (HeadInter head,
                                   HorizontalSide side,
                                   HeadInter other)
    {
        for (Relation rel : head.getSig().getRelations(head, SlurHeadRelation.class)) {
            if (((SlurHeadRelation) rel).getSide() == side) {
                final SlurInter slur = (SlurInter) head.getSig().getOppositeInter(head, rel);

                if (slur.isTie()) {
                    return true;
                }

                final SlurInter extension = slur.getExtension(side.opposite());
                final HeadInter end = (extension == null) ? null
                        : extension.getHead(side.opposite());

                if ((end == other) || ((end != null) && (end.getMirror() == other))) {
                    return true;
                }
            }
        }

        return false;
    }

    //--------------//
    // isWideEnough //
    //--------------//
    /**
     * Check the total width of the two arcs, as a tiny one needs a clear one on the other side.
     */
    private static boolean isWideEnough (Staff staff,
                                         CubicCurve2D first,
                                         CubicCurve2D second)
    {
        final double width = (first.getX2() - first.getX1()) + (second.getX2() - second.getX1());

        return width >= (constants.minTotalWidth.getValue() * staff.getSpecificInterline());
    }

    //---------//
    // signsIn //
    //---------//
    /**
     * Report the boxes of the clefs, accidentals, ledgers, dots and heads found in an area.
     * <p>
     * Their ink is not the ink of a tie.
     */
    private static List<Rectangle> signsIn (Rectangle area,
                                            HeadInter head)
    {
        final List<Rectangle> boxes = new ArrayList<>();

        for (Inter inter : head.getSig().inters(
                i -> (i instanceof AlterInter) || (i instanceof ClefInter)
                        || (i instanceof HeadInter) || (i instanceof LedgerInter)
                        || (i instanceof AugmentationDotInter))) {
            final Rectangle bounds = inter.getBounds();

            if ((bounds != null) && bounds.intersects(area)) {
                if (inter instanceof LedgerInter) {
                    bounds.grow(0, 1);
                }

                boxes.add(bounds);
            }
        }

        return boxes;
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.Ratio tieGrade = new Constant.Ratio(
                0.6,
                "Grade of a tie found across a system break");

        private final Constant.Ratio maxChordDx = new Constant.Ratio(
                1.6,
                "Maximum distance, in interlines, to the last (or first) head of the staff");

        private final Constant.Ratio minHeadGap = new Constant.Ratio(
                -0.7,
                "Minimum abscissa gap, in interlines, from head side to arc end");

        private final Constant.Ratio maxHeadGap = new Constant.Ratio(
                0.8,
                "Maximum abscissa gap, in interlines, from head side to arc end");

        private final Constant.Ratio maxReach = new Constant.Ratio(
                8.0,
                "Maximum distance, in interlines, from head side to the far end of the arc");

        private final Constant.Ratio minWidth = new Constant.Ratio(
                0.4,
                "Minimum width, in interlines, of an arc");

        private final Constant.Ratio minTotalWidth = new Constant.Ratio(
                1.8,
                "Minimum total width, in interlines, of the two arcs of a tie");

        private final Constant.Ratio minEndOffset = new Constant.Ratio(
                0.15,
                "Minimum ordinate gap, in interlines, from head center to arc end");

        private final Constant.Ratio maxEndOffset = new Constant.Ratio(
                1.1,
                "Maximum ordinate gap, in interlines, from head center to arc end");

        private final Constant.Ratio minSagitta = new Constant.Ratio(
                0.12,
                "Minimum height, in interlines, of an arc");

        private final Constant.Ratio maxSagitta = new Constant.Ratio(
                1.0,
                "Maximum height, in interlines, of an arc");

        private final Constant.Ratio maxSlope = new Constant.Ratio(
                0.7,
                "Maximum ratio of height to width of an arc");

        private final Constant.Ratio maxSameArcDy = new Constant.Ratio(
                0.15,
                "Maximum ordinate gap, in interlines, between an arc and a slur drawn by the same ink");

        private final Constant.Ratio minHitLength = new Constant.Ratio(
                0.35,
                "Minimum length, in interlines, of the arc with ink of its own");

        private final Constant.Ratio clearLength = new Constant.Ratio(
                0.25,
                "Distance, in interlines, beyond each end of an arc where there is no ink");
    }
}
