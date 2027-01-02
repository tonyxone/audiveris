//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                     V e c t o r B e a m s                                      //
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
package org.audiveris.omr.sheet.vector;

import org.audiveris.omr.math.LineUtil;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.SheetStub;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AbstractBeamInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.StemInter;
import org.audiveris.omr.sig.relation.BeamStemRelation;
import org.audiveris.omr.sig.relation.Relation;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.io.RandomAccessReadBufferedFile;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Rectangle;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Class <code>VectorBeams</code> gathers the beams that a vector PDF page draws, in sheet image
 * pixels.
 * <p>
 * Notation programs draw a beam as a filled quadrilateral with two vertical sides of the same
 * height, and a stem as a thin vertical rectangle or line. A beam touches a stem at one end at
 * least, unlike the strokes of a tremolo between two notes.
 */
public class VectorBeams
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Logger logger = LoggerFactory.getLogger(VectorBeams.class);

    /** The beams of each sheet, extracted once. */
    private static final Map<SheetStub, List<Beam>> cache = Collections.synchronizedMap(
            new WeakHashMap<>());

    /** The tremolos of each sheet, extracted with its beams. */
    private static final Map<SheetStub, List<Tremolo>> tremolos = Collections.synchronizedMap(
            new WeakHashMap<>());

    /** Maximum distance between the strokes of a tremolo and the stems around, in interlines. */
    private static final double MAX_STROKE_GAP = 2.0;

    /** Maximum distance between the ends of the strokes of a tremolo, in interlines. */
    private static final double MAX_STROKE_DX = 0.3;

    /** Minimum height of a beam side, in interlines. */
    private static final double MIN_HEIGHT = 0.2;

    /** Maximum height of a beam side, in interlines. */
    private static final double MAX_HEIGHT = 0.8;

    /** Maximum difference between both sides, in interlines. */
    private static final double MAX_HEIGHT_DIFF = 0.12;

    /** Minimum width of a beam, in interlines. */
    private static final double MIN_WIDTH = 0.5;

    /** Maximum width of a stem, in interlines. */
    private static final double MAX_STEM_WIDTH = 0.25;

    /** Minimum height of a stem, in interlines. */
    private static final double MIN_STEM_HEIGHT = 1.2;

    /** Maximum abscissa distance between a beam end and its stem, in interlines. */
    private static final double MAX_STEM_GAP = 0.3;

    /** Maximum abscissa distance between a stem drawn and the same one read, in beam heights. */
    private static final double MAX_READ_DX = 0.5;

    /** Maximum distance from the end of a stem to the median of its beam, in beam heights. */
    private static final double MAX_END_GAP = 0.3;

    /** Maximum abscissa distance between two pieces of a beam, in interlines. */
    private static final double MAX_PIECE_GAP = 0.15;

    /** Maximum ordinate distance between two pieces of a beam, in beam heights. */
    private static final double MAX_PIECE_DY = 0.15;

    /** Maximum difference in slope between the beams of a group. */
    private static final double MAX_SLOPE_DIFF = 0.03;

    /** Minimum height of a standard beam, relative to the usual beams of the page. */
    private static final double MIN_STANDARD_RATIO = 0.8;

    //~ Constructors -------------------------------------------------------------------------------

    private VectorBeams ()
    {
    }

    //~ Static Methods -----------------------------------------------------------------------------

    //----//
    // of //
    //----//
    /**
     * Report the beams that the PDF page of a sheet draws.
     *
     * @param sheet the sheet
     * @return the drawn beams, empty if the page is scanned or draws no heads of a music font
     */
    public static List<Beam> of (Sheet sheet)
    {
        if (VectorSymbols.of(sheet).isEmpty()) {
            return Collections.emptyList();
        }

        return cache.computeIfAbsent(sheet.getStub(), stub -> extract(sheet));
    }

    //------------//
    // tremolosOf //
    //------------//
    /**
     * Report the tremolos between two notes that the PDF page of a sheet draws.
     *
     * @param sheet the sheet
     * @return the drawn tremolos, perhaps none
     */
    public static List<Tremolo> tremolosOf (Sheet sheet)
    {
        of(sheet);

        return tremolos.getOrDefault(sheet.getStub(), Collections.emptyList());
    }

    //---------//
    // isDrawn //
    //---------//
    /**
     * Tell whether the PDF draws a beam.
     *
     * @param beam the beam or hook read
     * @return true if so
     */
    public static boolean isDrawn (Inter beam)
    {
        final Line2D median = ((AbstractBeamInter) beam).getMedian();

        return of(beam.getSig().getSystem().getSheet()).stream().anyMatch(
                b -> b.isSameAs(median));
    }

    //-------------//
    // isDrawnHook //
    //-------------//
    /**
     * Tell whether the PDF draws a beam as a hook.
     *
     * @param beam     the beam read
     * @param maxWidth maximum width of a hook
     * @return true if so
     */
    public static boolean isDrawnHook (AbstractBeamInter beam,
                                       double maxWidth)
    {
        return of(beam.getSig().getSystem().getSheet()).stream().anyMatch(
                b -> b.isHook(maxWidth) && b.isSameAs(beam.getMedian()));
    }

    //-----------//
    // linkStems //
    //-----------//
    /**
     * Link a beam with the stems it meets, when the PDF draws this beam.
     * <p>
     * The stem of a head is linked only with the first group of beams it reaches, but it may go
     * on to another beam farther.
     *
     * @param beam  the beam or hook
     * @param small true for a beam of small notes, false for one of standard notes. Nothing is
     *              done for a beam of both, or connected to small notes by one of its stems.
     */
    public static void linkStems (AbstractBeamInter beam,
                                  boolean small)
    {
        final SIGraph sig = beam.getSig();
        final Sheet sheet = sig.getSystem().getSheet();

        final List<Beam> all = of(sheet);
        final Beam drawn = all.stream().filter(b -> b.isSameAs(beam.getMedian())).findFirst()
                .orElse(null);

        if (drawn == null) {
            return;
        }

        final List<StemInter> stems = new ArrayList<>();
        final Set<Beam> group = new LinkedHashSet<>();

        for (Inter inter : sig.inters(StemInter.class)) {
            if (drawn.hasStem(inter.getBounds())) {
                stems.add((StemInter) inter);
                all.stream().filter(b -> b.hasStem(inter.getBounds())).forEach(group::add);
            }
        }

        // The beams that share a stem with this one bear notes of the same size
        for (Inter inter : sig.inters(StemInter.class)) {
            if (group.stream().anyMatch(b -> b.hasStem(inter.getBounds()))
                    && ((StemInter) inter).getHeads().stream().anyMatch(
                            h -> h.getShape().isSmallHead() != small)) {
                return;
            }
        }

        for (StemInter stem : stems) {
            if (!stem.getHeads().isEmpty() && (sig.getRelation(
                    beam,
                    stem,
                    BeamStemRelation.class) == null)) {
                final Point2D ext = LineUtil.intersection(stem.getMedian(), beam.getMedian());
                final BeamStemRelation rel = new BeamStemRelation();
                rel.setExtensionPoint(ext);
                rel.setBeamPortion(
                        BeamStemRelation.computeBeamPortion(beam, ext.getX(), sheet.getScale()));
                rel.setGrade(1);
                sig.addEdge(beam, stem, rel);
            }
        }
    }

    //---------------------//
    // unlinkCrossingStems //
    //---------------------//
    /**
     * Unlink a beam from the stems that go through it to a beam of another voice, as the PDF
     * draws them: two voices close to each other, as in Bach's Chaconne, have beams that cross.
     *
     * @param beam the beam
     */
    public static void unlinkCrossingStems (AbstractBeamInter beam)
    {
        final SIGraph sig = beam.getSig();
        final Line2D median = beam.getMedian();

        for (Beam drawn : of(sig.getSystem().getSheet())) {
            if (!drawn.crossing.isEmpty() && drawn.isSameAs(median)) {
                for (Relation rel : sig.getRelations(beam, BeamStemRelation.class)) {
                    if (drawn.isCrossedBy(sig.getOppositeInter(beam, rel).getBounds())) {
                        sig.removeEdge(rel);
                    }
                }
            }
        }
    }

    //---------//
    // extract //
    //---------//
    private static List<Beam> extract (Sheet sheet)
    {
        final SheetStub.SheetInput input = sheet.getStub().getSheetInput();
        final Path path = input.path;

        try (PDDocument doc = Loader.loadPDF(new RandomAccessReadBufferedFile(path.toString()))) {
            final PDPage page = doc.getPage(input.number - 1);
            final PDRectangle box = page.getCropBox();
            final PathCollector collector = new PathCollector(
                    page,
                    box,
                    sheet.getWidth() / box.getWidth(),
                    sheet.getHeight() / box.getHeight(),
                    sheet.getInterline());
            collector.processPage(page);

            final List<Beam> beams = collector.getBeams();
            tremolos.put(sheet.getStub(), collector.getTremolos());
            logger.info("Vector beams: {}", beams.size());

            return beams;
        } catch (IOException | RuntimeException ex) {
            logger.warn("Could not read vector beams from {} {}", path, ex.toString());

            return Collections.emptyList();
        }
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //------//
    // Beam //
    //------//
    /**
     * A beam drawn by the PDF.
     *
     * @param median its median line, from left to right, in sheet pixels
     * @param height the height of its vertical sides, in sheet pixels
     * @param small  true for a beam of small (cue or grace) notes
     * @param stems  the stems drawn on it, each one reaching its median line at least: a stem
     *               that stops short of it belongs to the beam of another voice
     * @param crossing the stems that go through it to a beam of another voice, not parallel
     * @param left   true if it has a stem at its left end
     * @param right  true if it has a stem at its right end
     */
    public static record Beam(Line2D median,
                              double height,
                              boolean small,
                              List<Line2D> stems,
                              List<Line2D> crossing,
                              boolean left,
                              boolean right)
    {
        /**
         * Tell whether a beam read on the image is this one.
         *
         * @param read the median line of the beam read
         * @return true if so
         */
        public boolean isSameAs (Line2D read)
        {
            final double x1 = Math.max(read.getX1(), median.getX1());
            final double x2 = Math.min(read.getX2(), median.getX2());
            final double minWidth = 0.5 * Math.max(
                    read.getX2() - read.getX1(),
                    median.getX2() - median.getX1());

            if ((x2 - x1) <= minWidth) {
                return false;
            }

            final double x = (x1 + x2) / 2;

            return Math.abs(LineUtil.yAtX(read, x) - LineUtil.yAtX(median, x)) <= (0.5 * height);
        }

        /**
         * Tell whether this beam is a hook: a short one, with a stem at one end only.
         *
         * @param maxWidth maximum width of a hook
         * @return true if so
         */
        public boolean isHook (double maxWidth)
        {
            return (left != right) && ((median.getX2() - median.getX1()) <= maxWidth);
        }

        /**
         * Tell whether a stem read on the image is drawn on this beam.
         *
         * @param stem the bounds of the stem read
         * @return true if so
         */
        public boolean hasStem (Rectangle stem)
        {
            return isAmong(stem, stems);
        }

        /**
         * Tell whether a stem read on the image goes through this beam to one of another voice.
         *
         * @param stem the bounds of the stem read
         * @return true if so
         */
        public boolean isCrossedBy (Rectangle stem)
        {
            return isAmong(stem, crossing) && !isAmong(stem, stems);
        }

        private boolean isAmong (Rectangle stem,
                                 List<Line2D> lines)
        {
            final double x = stem.getCenterX();

            return lines.stream().anyMatch(
                    s -> (Math.abs(s.getX1() - x) <= (MAX_READ_DX * height))
                            && (s.getY1() < (stem.y + stem.height)) && (s.getY2() > stem.y));
        }
    }

    //---------//
    // Tremolo //
    //---------//
    /**
     * A tremolo between two notes, drawn by the PDF as short beams that touch no stem.
     *
     * @param box     the bounds of its strokes, in sheet pixels
     * @param strokes the number of strokes
     * @param left    the stem before the strokes
     * @param right   the stem after the strokes
     */
    public static record Tremolo(Rectangle box,
                                 int strokes,
                                 Line2D left,
                                 Line2D right)
    {
    }

    //---------------//
    // PathCollector //
    //---------------//
    /**
     * Collects the quadrilaterals and the vertical lines that a page draws.
     */
    private static class PathCollector
            extends PDFGraphicsStreamEngine
    {
        private final PDRectangle box;

        private final double sx;

        private final double sy;

        private final double interline;

        /** The points of the current path, in sheet pixels. */
        private final List<Point2D> points = new ArrayList<>();

        /** Whether the current path is made of several parts or has curves. */
        private boolean complex;

        private final List<Line2D> medians = new ArrayList<>();

        private final List<Double> heights = new ArrayList<>();

        private final List<Line2D> stems = new ArrayList<>();

        PathCollector (PDPage page,
                       PDRectangle box,
                       double sx,
                       double sy,
                       double interline)
        {
            super(page);
            this.box = box;
            this.sx = sx;
            this.sy = sy;
            this.interline = interline;
        }

        //----------//
        // getBeams //
        //----------//
        List<Beam> getBeams ()
        {
            final List<Beam> beams = new ArrayList<>();

            if (heights.isEmpty()) {
                return beams;
            }

            joinPieces();

            // Measured high in the range, since small notes can make most of a page
            final double usual = heights.stream().sorted().toList().get(
                    (heights.size() * 9) / 10);

            for (int i = 0; i < medians.size(); i++) {
                final Line2D median = medians.get(i);
                final double height = heights.get(i);
                final List<Line2D> onBeam = new ArrayList<>();
                final List<Line2D> crossing = new ArrayList<>();

                for (Line2D stem : stems) {
                    if (isOnBeam(stem, median, height)) {
                        (isCrossing(stem, median, height) ? crossing : onBeam).add(stem);
                    }
                }

                final boolean left = isAt(onBeam, median.getX1());
                final boolean right = isAt(onBeam, median.getX2());

                if (left || right) {
                    final boolean small = height < (MIN_STANDARD_RATIO * usual);
                    beams.add(new Beam(median, height, small, onBeam, crossing, left, right));
                }
            }

            return beams;
        }

        //-------------//
        // getTremolos //
        //-------------//
        /**
         * Report the strokes, one above the other, that lie between two stems and touch none.
         */
        List<Tremolo> getTremolos ()
        {
            final List<Line2D> strokes = new ArrayList<>();

            for (int i = 0; i < medians.size(); i++) {
                final Line2D median = medians.get(i);
                final double height = heights.get(i);

                if (stems.stream().noneMatch(stem -> isOnBeam(stem, median, height))) {
                    strokes.add(median);
                }
            }

            final List<Tremolo> found = new ArrayList<>();
            final double maxDx = MAX_STROKE_DX * interline;

            while (!strokes.isEmpty()) {
                final Line2D first = strokes.get(0);
                final List<Line2D> column = new ArrayList<>(List.of(first));
                boolean grown = true;

                while (grown) {
                    grown = false;

                    for (Line2D stroke : strokes) {
                        if (!column.contains(stroke)
                                && (Math.abs(stroke.getX1() - first.getX1()) <= maxDx)
                                && (Math.abs(stroke.getX2() - first.getX2()) <= maxDx)
                                && column.stream().anyMatch(
                                        s -> Math.abs(s.getY1() - stroke.getY1()) <= (1.5
                                                * interline))) {
                            column.add(stroke);
                            grown = true;

                            break;
                        }
                    }
                }

                strokes.removeAll(column);

                final Rectangle box = new Rectangle(column.get(0).getBounds());
                column.forEach(stroke -> box.add(stroke.getBounds()));

                final Line2D left = stemBeside(box, true);
                final Line2D right = stemBeside(box, false);

                if ((left != null) && (right != null)) {
                    found.add(new Tremolo(box, column.size(), left, right));
                }
            }

            return found;
        }

        /**
         * Report the closest stem on a side of some strokes, at their height.
         */
        private Line2D stemBeside (Rectangle box,
                                   boolean onLeft)
        {
            Line2D best = null;
            double bestDx = MAX_STROKE_GAP * interline;

            for (Line2D stem : stems) {
                final double dx = onLeft ? (box.getMinX() - stem.getX1())
                        : (stem.getX1() - box.getMaxX());

                if ((dx > 0) && (dx <= bestDx) && (stem.getY1() <= (box.getCenterY() + interline))
                        && (stem.getY2() >= (box.getCenterY() - interline))) {
                    best = stem;
                    bestDx = dx;
                }
            }

            return best;
        }

        /**
         * Join the pieces of a beam drawn from stem to stem, one after the other on the same line,
         * as in Beethoven's sonata op. 49 no. 2.
         */
        private void joinPieces ()
        {
            for (int i = 0; i < medians.size(); i++) {
                int next;

                while ((next = nextPiece(i)) >= 0) {
                    final Line2D joined = new Line2D.Double(
                            medians.get(i).getP1(),
                            medians.get(next).getP2());
                    medians.set(i, joined);
                    medians.remove(next);
                    heights.remove(next);

                    if (next < i) {
                        i--;
                    }
                }
            }
        }

        /**
         * Report the index of the piece that starts where the provided one ends, or -1.
         */
        private int nextPiece (int index)
        {
            final Line2D one = medians.get(index);
            final double height = heights.get(index);

            for (int i = 0; i < medians.size(); i++) {
                final Line2D two = medians.get(i);

                if ((i != index) && (Math.abs(two.getX1() - one.getX2()) <= (MAX_PIECE_GAP
                        * interline)) && (Math.abs(two.getY1() - one.getY2()) <= (MAX_PIECE_DY
                                * height)) && (Math.abs(LineUtil.getSlope(one) - LineUtil
                                        .getSlope(two)) <= MAX_SLOPE_DIFF) && (Math.abs(
                                                heights.get(i) - height) <= (MAX_PIECE_DY
                                                        * height))) {
                    return i;
                }
            }

            return -1;
        }

        private boolean isAt (List<Line2D> lines,
                              double x)
        {
            return lines.stream().anyMatch(
                    s -> Math.abs(s.getX1() - x) <= (MAX_STEM_GAP * interline));
        }

        /**
         * Tell whether a stem goes through a beam, and ends at another one which is not parallel.
         */
        private boolean isCrossing (Line2D stem,
                                    Line2D median,
                                    double height)
        {
            if (endsAt(stem, median, height)) {
                return false;
            }

            final double slope = LineUtil.getSlope(median);

            for (int i = 0; i < medians.size(); i++) {
                final Line2D other = medians.get(i);

                if ((Math.abs(LineUtil.getSlope(other) - slope) > MAX_SLOPE_DIFF) && isOnBeam(
                        stem,
                        other,
                        heights.get(i)) && endsAt(stem, other, heights.get(i))) {
                    return true;
                }
            }

            return false;
        }

        private boolean endsAt (Line2D stem,
                                Line2D median,
                                double height)
        {
            final double y = LineUtil.yAtX(median, stem.getX1());

            return Math.min(Math.abs(y - stem.getY1()), Math.abs(y - stem.getY2())) <= (0.6
                    * height);
        }

        private boolean isOnBeam (Line2D stem,
                                  Line2D median,
                                  double height)
        {
            final double x = stem.getX1();
            final double dx = MAX_STEM_GAP * interline;

            if ((x < (median.getX1() - dx)) || (x > (median.getX2() + dx))) {
                return false;
            }

            final double y = LineUtil.yAtX(median, x);
            final double dy = MAX_END_GAP * height;

            return (y >= (stem.getY1() - dy)) && (y <= (stem.getY2() + dy));
        }

        //---------//
        // endPath //
        //---------//
        private void endOfPath (boolean filled)
        {
            if (!complex && !points.isEmpty()) {
                final double x1 = points.stream().mapToDouble(Point2D::getX).min().getAsDouble();
                final double x2 = points.stream().mapToDouble(Point2D::getX).max().getAsDouble();
                final double y1 = points.stream().mapToDouble(Point2D::getY).min().getAsDouble();
                final double y2 = points.stream().mapToDouble(Point2D::getY).max().getAsDouble();

                if ((x2 - x1) <= (MAX_STEM_WIDTH * interline)) {
                    if ((y2 - y1) >= (MIN_STEM_HEIGHT * interline)) {
                        final double x = (x1 + x2) / 2;
                        stems.add(new Line2D.Double(x, y1, x, y2));
                    }
                } else if (filled && ((x2 - x1) >= (MIN_WIDTH * interline))) {
                    checkBeam(x1, x2);
                }
            }

            points.clear();
            complex = false;
        }

        private void checkBeam (double x1,
                                double x2)
        {
            final double[] left = side(x1);
            final double[] right = side(x2);

            if ((left == null) || (right == null)) {
                return;
            }

            final double height = left[1] - left[0];

            if ((height < (MIN_HEIGHT * interline)) || (height > (MAX_HEIGHT * interline))
                    || (Math.abs(right[1] - right[0] - height) > (MAX_HEIGHT_DIFF * interline))) {
                return;
            }

            final Line2D median = new Line2D.Double(
                    x1,
                    (left[0] + left[1]) / 2,
                    x2,
                    (right[0] + right[1]) / 2);

            // The same beam may be drawn twice
            if (medians.stream().noneMatch(
                    m -> (m.getP1().distance(median.getP1()) < 2) && (m.getP2().distance(
                            median.getP2()) < 2))) {
                medians.add(median);
                heights.add(height);
            }
        }

        /**
         * Report the top and bottom ordinates of the path at provided abscissa, or null if all
         * its points are not on either side.
         */
        private double[] side (double x)
        {
            final double[] ys = points.stream().filter(p -> Math.abs(p.getX() - x) < 1.5)
                    .mapToDouble(Point2D::getY).sorted().toArray();

            return (ys.length < 2) ? null : new double[] { ys[0], ys[ys.length - 1] };
        }

        private Point2D pixel (double x,
                               double y)
        {
            return new Point2D.Double(
                    (x - box.getLowerLeftX()) * sx,
                    (box.getUpperRightY() - y) * sy);
        }

        @Override
        public void appendRectangle (Point2D p0,
                                     Point2D p1,
                                     Point2D p2,
                                     Point2D p3)
        {
            complex |= !points.isEmpty();

            for (Point2D p : List.of(p0, p1, p2, p3)) {
                points.add(pixel(p.getX(), p.getY()));
            }
        }

        @Override
        public void drawImage (PDImage pdImage)
        {
            // Not used
        }

        @Override
        public void clip (int windingRule)
        {
            // Not used
        }

        @Override
        public void moveTo (float x,
                            float y)
        {
            complex |= (points.size() > 1);

            if (points.size() == 1) {
                points.clear();
            }

            points.add(pixel(x, y));
        }

        @Override
        public void lineTo (float x,
                            float y)
        {
            points.add(pixel(x, y));
            complex |= (points.size() > 6);
        }

        @Override
        public void curveTo (float x1,
                             float y1,
                             float x2,
                             float y2,
                             float x3,
                             float y3)
        {
            complex = true;
            points.add(pixel(x3, y3));
        }

        @Override
        public Point2D getCurrentPoint ()
        {
            // Needed in user space, only for curves, which are ignored
            return new Point2D.Float(0, 0);
        }

        @Override
        public void closePath ()
        {
            // Nothing to do, the first point is known
        }

        @Override
        public void endPath ()
        {
            points.clear();
            complex = false;
        }

        @Override
        public void strokePath ()
        {
            endOfPath(false);
        }

        @Override
        public void fillPath (int windingRule)
        {
            endOfPath(true);
        }

        @Override
        public void fillAndStrokePath (int windingRule)
        {
            endOfPath(true);
        }

        @Override
        public void shadingFill (COSName shadingName)
        {
            endPath();
        }
    }
}
