//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                       T i e F i n d e r                                        //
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
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.sheet.Picture;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.grid.LineInfo;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AlterInter;
import org.audiveris.omr.sig.inter.HeadChordInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.Inters;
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
import java.util.Collections;
import java.util.List;

/**
 * Class <code>TieFinder</code> looks, on a scan, for the ties the slurs builder has missed.
 * <p>
 * Many ties are nearly flat, and run along a staff line for most of their length. Once the staff
 * lines are erased, just two short ends are left, too far apart to be joined: the tie is missed and
 * its second note is played again (Beethoven's fifth symphony, piano reduction).
 * <p>
 * Between two consecutive heads of one pitch in a staff, a shallow arc is fitted to the ink of the
 * image. Where the arc lies on a staff line, or where a stem or a barline crosses it, the image
 * tells nothing, nor does it in an accidental, a ledger or another head. Everywhere else the arc
 * must be inked, with no more thickness than a slur, and notably near both ends.
 * <p>
 * Heads close to each other are left out: their ledgers can look like a short arc, and a short
 * tie is steep enough to be found by the slurs builder.
 */
public class TieFinder
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(TieFinder.class);

    /** Exponents of the arc: 2 for a parabola, 3 for a flatter middle. */
    private static final int[] EXPONENTS = { 2, 3 };

    //~ Instance fields ----------------------------------------------------------------------------

    private final SystemInfo system;

    private final Sheet sheet;

    private final SIGraph sig;

    private final Scale scale;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new <code>TieFinder</code> object.
     *
     * @param system the system to process
     */
    public TieFinder (SystemInfo system)
    {
        this.system = system;
        sheet = system.getSheet();
        sig = system.getSig();
        scale = sheet.getScale();
    }

    //~ Methods ------------------------------------------------------------------------------------

    //---------//
    // process //
    //---------//
    /**
     * Look for missed ties in the system.
     */
    public void process ()
    {
        final ByteProcessor buffer = sheet.getPicture().getSource(Picture.SourceKey.BINARY);

        if (buffer == null) {
            return;
        }

        final List<Inter> systemHeadChords = sig.inters(HeadChordInter.class);

        for (Staff staff : system.getStaves()) {
            if (staff.isTablature()) {
                continue;
            }

            final List<HeadInter> heads = new ArrayList<>();

            for (Inter inter : sig.inters(HeadInter.class)) {
                final HeadInter head = (HeadInter) inter;

                if ((head.getStaff() == staff) && !head.getShape().isSmallHead()
                        && (head.getChord() != null)) {
                    heads.add(head);
                }
            }

            Collections.sort(heads, Inters.byAbscissa);

            for (int i = 0; i < heads.size(); i++) {
                final HeadInter left = heads.get(i);
                final HeadInter right = nextOnPitch(heads, i);

                if ((right == null) || isTied(left, LEFT) || isTied(right, RIGHT)) {
                    continue;
                }

                final CubicCurve2D curve = findArc(buffer, staff, left, right);

                if (curve != null) {
                    addTie(curve, left, right, systemHeadChords);
                }
            }
        }
    }

    //--------//
    // addTie //
    //--------//
    private void addTie (CubicCurve2D curve,
                         HeadInter left,
                         HeadInter right,
                         List<Inter> systemHeadChords)
    {
        final boolean above = curve.getCtrlY1() < curve.getY1();
        final SlurInter slur = new SlurInter(curve, above, constants.tieGrade.getValue());
        slur.setStaff(left.getStaff());
        sig.addVertex(slur);
        sig.addEdge(slur, left, new SlurHeadRelation(LEFT));
        sig.addEdge(slur, right, new SlurHeadRelation(RIGHT));
        slur.checkStaffTie(systemHeadChords);

        if (slur.isTie()) {
            logger.info("S#{} tie found between {} and {}", system.getId(), left, right);
        } else {
            slur.remove();
        }
    }

    //---------//
    // findArc //
    //---------//
    /**
     * Fit an arc between two heads to the ink of the image.
     *
     * @param buffer the binary image
     * @param staff  the containing staff
     * @param left   the head on left
     * @param right  the head on right
     * @return the curve of the best arc, or null if none
     */
    private CubicCurve2D findArc (ByteProcessor buffer,
                                  Staff staff,
                                  HeadInter left,
                                  HeadInter right)
    {
        final int interline = staff.getSpecificInterline();
        final Rectangle lb = left.getBounds();
        final Rectangle rb = right.getBounds();
        final int xLeft = lb.x + lb.width;
        final int xRight = rb.x - 1;
        final double yLeft = lb.y + (lb.height / 2.0);
        final double yRight = rb.y + (rb.height / 2.0);
        final int sideStep = Math.max(1, interline / 4);
        final int minOffset = (int) Math.rint(constants.minEndOffset.getValue() * interline);
        final int maxOffset = (int) Math.rint(constants.maxEndOffset.getValue() * interline);
        final int minSagitta = (int) Math.rint(constants.minSagitta.getValue() * interline);
        final int maxSagitta = (int) Math.rint(constants.maxSagitta.getValue() * interline);

        final int reach = 2 + maxOffset + maxSagitta;
        final Rectangle area = new Rectangle(
                xLeft - sideStep,
                (int) Math.floor(Math.min(yLeft, yRight)) - reach,
                (xRight - xLeft) + (2 * sideStep) + 1,
                (int) Math.ceil(Math.abs(yRight - yLeft)) + (2 * reach) + 1);
        final Columns columns = new Columns(
                buffer,
                staff,
                interline,
                area,
                signsBetween(left, right),
                constants.minHitLength.getValue());
        CubicCurve2D best = null;
        double bestScore = 0;

        for (int i = -1; i <= 2; i++) {
            for (int j = -1; j <= 2; j++) {
                final int x1 = xLeft + (i * sideStep);
                final int x2 = xRight - (j * sideStep);

                if ((x2 - x1) < interline) {
                    continue;
                }

                for (int exponent : EXPONENTS) {
                    final double[] shape = shapeOf(x2 - x1 + 1, exponent);

                    for (int dir : new int[] { -1, 1 }) {
                        for (int offset = minOffset; offset <= maxOffset; offset++) {
                            final double y1 = yLeft + (dir * offset);
                            final double y2 = yRight + (dir * offset);

                            for (int sagitta = minSagitta; sagitta <= maxSagitta; sagitta++) {
                                final double score = columns.score(
                                        x1,
                                        y1,
                                        y2,
                                        dir * sagitta,
                                        shape);

                                if (score > bestScore) {
                                    bestScore = score;
                                    best = curveOf(x1, y1, x2, y2, dir * sagitta);
                                }
                            }
                        }
                    }
                }
            }
        }

        return best;
    }

    //---------//
    // shapeOf //
    //---------//
    /**
     * Report the relative height, from 0 at both ends to 1 at middle, of each column of an arc.
     */
    static double[] shapeOf (int width,
                                     int exponent)
    {
        final double[] shape = new double[width];

        for (int i = 0; i < width; i++) {
            final double u = Math.abs(((2.0 * i) / (width - 1)) - 1);
            shape[i] = 1 - ((exponent == 2) ? (u * u) : (u * u * u));
        }

        return shape;
    }

    //---------//
    // curveOf //
    //---------//
    static CubicCurve2D curveOf (double x1,
                                         double y1,
                                         double x2,
                                         double y2,
                                         double sagitta)
    {
        final double dx = (x2 - x1) / 4;
        final double dy = (4 * sagitta) / 3; // So that the curve middle is at sagitta

        return new CubicCurve2D.Double(
                x1,
                y1,
                x1 + dx,
                y1 + ((y2 - y1) / 4) + dy,
                x2 - dx,
                y2 - ((y2 - y1) / 4) + dy,
                x2,
                y2);
    }

    //--------//
    // isTied //
    //--------//
    /**
     * Tell whether a head already has a tie, being at the provided side of it.
     */
    private boolean isTied (HeadInter head,
                            HorizontalSide side)
    {
        for (Relation rel : sig.getRelations(head, SlurHeadRelation.class)) {
            if (((SlurHeadRelation) rel).getSide() == side) {
                final SlurInter slur = (SlurInter) sig.getOppositeInter(head, rel);
                final HeadInter other = slur.getHead(side.opposite());

                if (slur.isTie() || ((other != null) && (other.getStaff() == head.getStaff())
                        && (other.getIntegerPitch() == head.getIntegerPitch()))) {
                    return true;
                }
            }
        }

        return false;
    }

    //-------------//
    // nextOnPitch //
    //-------------//
    /**
     * Report the next head on the same pitch, if close enough.
     */
    private HeadInter nextOnPitch (List<HeadInter> heads,
                                   int index)
    {
        final HeadInter left = heads.get(index);
        final int right = left.getBounds().x + left.getBounds().width;
        final int maxGap = scale.toPixels(constants.maxHeadGap);
        final int minGap = scale.toPixels(constants.minHeadGap);

        for (HeadInter head : heads.subList(index + 1, heads.size())) {
            final int gap = head.getBounds().x - right;

            if (gap > maxGap) {
                return null;
            }

            if ((head.getIntegerPitch() == left.getIntegerPitch()) && (head.getChord() != left
                    .getChord()) && (head.getMirror() != left)) {
                return (gap >= minGap) ? head : null;
            }
        }

        return null;
    }

    //--------------//
    // signsBetween //
    //--------------//
    /**
     * Report the boxes of the accidentals, ledgers and other heads found between two heads.
     * <p>
     * Their ink is not the ink of a tie.
     */
    private List<Rectangle> signsBetween (HeadInter left,
                                          HeadInter right)
    {
        final Rectangle box = left.getBounds().union(right.getBounds());
        box.grow(0, 3 * scale.getInterline());

        final List<Rectangle> boxes = new ArrayList<>();

        for (Inter inter : sig.inters(
                i -> (i instanceof AlterInter) || (i instanceof HeadInter)
                        || (i instanceof LedgerInter))) {
            if ((inter != left) && (inter != right) && (inter != left.getMirror())
                    && (inter != right.getMirror())) {
                final Rectangle bounds = inter.getBounds();

                if ((bounds != null) && bounds.intersects(box)) {
                    if (inter instanceof LedgerInter) {
                        bounds.grow(0, 1);
                    }

                    boxes.add(bounds);
                }
            }
        }

        return boxes;
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //---------//
    // Columns //
    //---------//
    /**
     * The ink of the image, as seen from an arc.
     * <p>
     * The arcs tried between two heads share most of their pixels, so the state of each pixel is
     * computed just once.
     */
    static class Columns
    {
        private final ByteProcessor buffer;

        private final int maxThickness;

        private final double minHits;

        private final double lineMargin;

        private final List<Rectangle> signs;

        private final Rectangle area;

        /** State of each pixel in the area, by column then row, null if not yet known. */
        private final State[][] states;

        /** Ordinates of the staff lines, by column. */
        private final double[][] lineYs;

        Columns (ByteProcessor buffer,
                 Staff staff,
                 int interline,
                 Rectangle area,
                 List<Rectangle> signs,
                 double minHitLength)
        {
            this.buffer = buffer;
            this.area = area;
            this.signs = signs;
            states = new State[area.width][area.height];
            maxThickness = (int) Math.rint(constants.maxThickness.getValue() * interline);
            minHits = minHitLength * interline;

            final List<LineInfo> lines = staff.getLines();
            final Scale scale = staff.getSystem().getSheet().getScale();
            lineMargin = (scale.getFore() / 2.0) + 1.5;
            lineYs = new double[area.width][lines.size()];

            for (int i = 0; i < area.width; i++) {
                for (int l = 0; l < lines.size(); l++) {
                    lineYs[i][l] = lines.get(l).yAt((double) (area.x + i));
                }
            }
        }

        /**
         * Score an arc.
         *
         * @return the share of the columns that tell something, 0 if the arc is not there
         */
        double score (int x1,
                      double y1,
                      double y2,
                      double sagitta,
                      double[] shape)
        {
            final int width = shape.length;
            final double slope = (y2 - y1) / (width - 1);
            final int maxMisses = (int) (constants.maxMissRatio.getValue() * width);
            final int third = width / 3;
            int hits = 0;
            int leftHits = 0;
            int rightHits = 0;
            int misses = 0;

            for (int i = 0; i < width; i++) {
                final double y = y1 + (i * slope) + (sagitta * shape[i]);

                switch (stateAt(x1 + i, (int) Math.rint(y))) {
                    case INK -> {
                        hits++;

                        if (i < third) {
                            leftHits++;
                        } else if ((width - 1 - i) < third) {
                            rightHits++;
                        }
                    }
                    case WHITE -> {
                        if (++misses > maxMisses) {
                            return 0;
                        }
                    }
                    case UNKNOWN -> {}
                }
            }

            final double minSide = constants.minSideHitRatio.getValue() * third;

            if ((leftHits < minSide) || (rightHits < minSide)
                    || (hits < (constants.minHitRatio.getValue() * width)) || (hits < minHits)) {
                return 0;
            }

            return (hits - (3.0 * misses)) / width;
        }

        State stateAt (int x,
                       int row)
        {
            final State[] column = states[x - area.x];
            final int index = row - area.y;

            if (column[index] == null) {
                column[index] = computeState(x, row);
            }

            return column[index];
        }

        private State computeState (int x,
                                    int row)
        {
            if ((x < 0) || (x >= buffer.getWidth()) || (row < (maxThickness + 2))
                    || (row >= (buffer.getHeight() - maxThickness - 2))) {
                return State.WHITE;
            }

            for (double lineY : lineYs[x - area.x]) {
                if (Math.abs(lineY - row) <= lineMargin) {
                    return State.UNKNOWN;
                }
            }

            for (Rectangle sign : signs) {
                if (sign.contains(x, row)) {
                    return State.UNKNOWN;
                }
            }

            int ink = -1;

            for (int dy : new int[] { 0, -1, 1 }) {
                if (buffer.get(x, row + dy) == 0) {
                    ink = row + dy;

                    break;
                }
            }

            if (ink == -1) {
                return State.WHITE;
            }

            // Thickness of the vertical run
            int run = 1;

            for (int r = ink - 1; (run <= maxThickness) && (buffer.get(x, r) == 0); r--) {
                run++;
            }

            for (int r = ink + 1; (run <= maxThickness) && (buffer.get(x, r) == 0); r++) {
                run++;
            }

            return (run <= maxThickness) ? State.INK : State.UNKNOWN;
        }
    }

    static enum State
    {
        INK,
        WHITE,
        UNKNOWN;
    }

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.Ratio tieGrade = new Constant.Ratio(
                0.6,
                "Grade of a tie found between two heads");

        private final Scale.Fraction minHeadGap = new Scale.Fraction(
                2.35,
                "Minimum gap between two tied heads");

        private final Scale.Fraction maxHeadGap = new Scale.Fraction(
                20,
                "Maximum gap between two tied heads");

        private final Constant.Ratio minEndOffset = new Constant.Ratio(
                0.15,
                "Minimum ordinate gap, in interlines, from head center to tie end");

        private final Constant.Ratio maxEndOffset = new Constant.Ratio(
                1.1,
                "Maximum ordinate gap, in interlines, from head center to tie end");

        private final Constant.Ratio minSagitta = new Constant.Ratio(
                0.25,
                "Minimum height, in interlines, of the arc of a tie");

        private final Constant.Ratio maxSagitta = new Constant.Ratio(
                1.2,
                "Maximum height, in interlines, of the arc of a tie");

        private final Constant.Ratio maxThickness = new Constant.Ratio(
                0.5,
                "Maximum thickness, in interlines, of a tie");

        private final Constant.Ratio maxMissRatio = new Constant.Ratio(
                0.08,
                "Maximum share of the arc with no ink");

        private final Constant.Ratio minHitRatio = new Constant.Ratio(
                0.3,
                "Minimum share of the arc with ink of its own");

        private final Constant.Ratio minHitLength = new Constant.Ratio(
                0.8,
                "Minimum length, in interlines, of the arc with ink of its own");

        private final Constant.Ratio minSideHitRatio = new Constant.Ratio(
                0.4,
                "Minimum share of each side third of the arc with ink of its own");
    }
}
