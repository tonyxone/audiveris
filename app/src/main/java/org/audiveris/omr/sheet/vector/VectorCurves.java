//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                    V e c t o r C u r v e s                                     //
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

import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.SheetStub;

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

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Class <code>VectorCurves</code> gathers the curved paths that a vector PDF page draws, in sheet
 * image pixels.
 * <p>
 * Notation programs draw slurs and ties as paths, while the symbols of a music font, such as
 * flags, accidentals and rests, are not paths of the page.
 */
public class VectorCurves
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Logger logger = LoggerFactory.getLogger(VectorCurves.class);

    /** Minimum number of straight pieces for a path with no curve to stand for a curve. */
    private static final int MIN_PIECES = 8;

    /** Maximum distance from a slur to the outline of a drawn curve, in interlines. */
    private static final double MAX_DISTANCE = 0.4;

    /** Maximum distance between a curve and its flattened version, in pixels. */
    private static final double FLATNESS = 0.5;

    /** Where a slur is looked up, as parts of its length. */
    private static final double[] PROBES = { 0.25, 0.5, 0.75 };

    //~ Instance fields ----------------------------------------------------------------------------

    /** The drawn curves. */
    private final List<Curve> curves;

    /** Maximum distance from a slur to the outline of a drawn curve, in pixels. */
    private final double maxDistance;

    //~ Constructors -------------------------------------------------------------------------------

    private VectorCurves (List<Curve> curves,
                          double maxDistance)
    {
        this.curves = curves;
        this.maxDistance = maxDistance;
    }

    //~ Methods ------------------------------------------------------------------------------------

    //---------//
    // isDrawn //
    //---------//
    /**
     * Tell whether the PDF draws a curve along the provided slur.
     *
     * @param slur the curve of a slur, in sheet pixels
     * @return true if most of the slur lies on drawn curves
     */
    public boolean isDrawn (CubicCurve2D slur)
    {
        int hits = 0;

        for (double t : PROBES) {
            final double u = 1 - t;
            final double a = u * u * u;
            final double b = 3 * u * u * t;
            final double c = 3 * u * t * t;
            final double d = t * t * t;
            final double x = (a * slur.getX1()) + (b * slur.getCtrlX1()) + (c * slur.getCtrlX2())
                    + (d * slur.getX2());
            final double y = (a * slur.getY1()) + (b * slur.getCtrlY1()) + (c * slur.getCtrlY2())
                    + (d * slur.getY2());

            if (curves.stream().anyMatch(curve -> curve.isNear(x, y, maxDistance))) {
                hits++;
            }
        }

        return (2 * hits) > PROBES.length;
    }

    //~ Static Methods -----------------------------------------------------------------------------

    //----//
    // of //
    //----//
    /**
     * Report the curves that the PDF page of a sheet draws.
     *
     * @param sheet the sheet
     * @return the drawn curves, or null if the page is scanned, draws no heads of a music font,
     *         or could not be read
     */
    public static VectorCurves of (Sheet sheet)
    {
        if (VectorSymbols.of(sheet).isEmpty()) {
            return null;
        }

        final SheetStub.SheetInput input = sheet.getStub().getSheetInput();
        final Path path = input.path;

        try (PDDocument doc = Loader.loadPDF(new RandomAccessReadBufferedFile(path.toString()))) {
            final PDPage page = doc.getPage(input.number - 1);
            final PDRectangle box = page.getCropBox();
            final AffineTransform toPixels = AffineTransform.getScaleInstance(
                    sheet.getWidth() / box.getWidth(),
                    -sheet.getHeight() / box.getHeight());
            toPixels.translate(-box.getLowerLeftX(), -box.getUpperRightY());

            final CurveCollector collector = new CurveCollector(page, toPixels);
            collector.processPage(page);
            logger.debug("Vector curves: {}", collector.curves.size());

            return new VectorCurves(collector.curves, MAX_DISTANCE * sheet.getInterline());
        } catch (IOException | RuntimeException ex) {
            logger.warn("Could not read vector curves from {} {}", path, ex.toString());

            return null;
        }
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-------//
    // Curve //
    //-------//
    /**
     * The outline of a drawn curve.
     *
     * @param box   its bounds, in sheet pixels
     * @param lines its flattened outline, in sheet pixels
     */
    private static record Curve(Rectangle2D box,
                                List<Line2D> lines)
    {
        /** Build the outline of a path. */
        static Curve of (Shape path)
        {
            final List<Line2D> lines = new ArrayList<>();
            final double[] c = new double[6];
            Point2D start = null;
            Point2D last = null;

            for (PathIterator it = path.getPathIterator(null, FLATNESS); !it.isDone(); it.next()) {
                final int type = it.currentSegment(c);

                if (type == PathIterator.SEG_MOVETO) {
                    start = last = new Point2D.Double(c[0], c[1]);
                } else {
                    final Point2D next = (type == PathIterator.SEG_CLOSE) ? start
                            : new Point2D.Double(c[0], c[1]);
                    lines.add(new Line2D.Double(last, next));
                    last = next;
                }
            }

            return new Curve(path.getBounds2D(), lines);
        }

        boolean isNear (double x,
                        double y,
                        double distance)
        {
            return (x >= (box.getMinX() - distance)) && (x <= (box.getMaxX() + distance))
                    && (y >= (box.getMinY() - distance)) && (y <= (box.getMaxY() + distance))
                    && lines.stream().anyMatch(line -> line.ptSegDist(x, y) <= distance);
        }
    }

    //----------------//
    // CurveCollector //
    //----------------//
    /**
     * Collects the curved paths that a page draws.
     */
    private static class CurveCollector
            extends PDFGraphicsStreamEngine
    {
        final List<Curve> curves = new ArrayList<>();

        /** From page space to sheet pixels. */
        private final AffineTransform toPixels;

        /** The current path, in page space. */
        private final Path2D path = new Path2D.Double();

        private int lineCount;

        private boolean curved;

        CurveCollector (PDPage page,
                        AffineTransform toPixels)
        {
            super(page);
            this.toPixels = toPixels;
        }

        /** The current path gets painted. */
        private void paint ()
        {
            if (curved || (lineCount >= MIN_PIECES)) {
                curves.add(Curve.of(toPixels.createTransformedShape(path)));
            }

            endPath();
        }

        @Override
        public void appendRectangle (Point2D p0,
                                     Point2D p1,
                                     Point2D p2,
                                     Point2D p3)
        {
            path.moveTo(p0.getX(), p0.getY());
            path.lineTo(p1.getX(), p1.getY());
            path.lineTo(p2.getX(), p2.getY());
            path.lineTo(p3.getX(), p3.getY());
            path.closePath();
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
            path.moveTo(x, y);
        }

        @Override
        public void lineTo (float x,
                            float y)
        {
            if (path.getCurrentPoint() == null) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
                lineCount++;
            }
        }

        @Override
        public void curveTo (float x1,
                             float y1,
                             float x2,
                             float y2,
                             float x3,
                             float y3)
        {
            if (path.getCurrentPoint() == null) {
                path.moveTo(x1, y1);
            }

            path.curveTo(x1, y1, x2, y2, x3, y3);
            curved = true;
        }

        @Override
        public Point2D getCurrentPoint ()
        {
            return path.getCurrentPoint();
        }

        @Override
        public void closePath ()
        {
            if (path.getCurrentPoint() != null) {
                path.closePath();
            }
        }

        @Override
        public void endPath ()
        {
            path.reset();
            lineCount = 0;
            curved = false;
        }

        @Override
        public void strokePath ()
        {
            paint();
        }

        @Override
        public void fillPath (int windingRule)
        {
            paint();
        }

        @Override
        public void fillAndStrokePath (int windingRule)
        {
            paint();
        }

        @Override
        public void shadingFill (COSName shadingName)
        {
            endPath();
        }
    }
}
