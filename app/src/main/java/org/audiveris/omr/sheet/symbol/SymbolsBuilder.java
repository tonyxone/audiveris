//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                   S y m b o l s B u i l d e r                                  //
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

import org.audiveris.omr.classifier.Classifier;
import org.audiveris.omr.classifier.Evaluation;
import org.audiveris.omr.classifier.ShapeClassifier;
import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Glyph;
import org.audiveris.omr.glyph.GlyphCluster;
import org.audiveris.omr.glyph.GlyphFactory;
import org.audiveris.omr.glyph.GlyphGroup;
import org.audiveris.omr.glyph.GlyphLink;
import org.audiveris.omr.glyph.Glyphs;
import org.audiveris.omr.glyph.Grades;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.glyph.ShapeSet;
import org.audiveris.omr.math.GeoUtil;
import org.audiveris.omr.run.Orientation;
import org.audiveris.omr.run.RunTable;
import org.audiveris.omr.run.RunTableFactory;
import org.audiveris.omr.score.TimeRational;
import org.audiveris.omr.sheet.Picture;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.grid.LineInfo;
import org.audiveris.omr.sheet.vector.VectorChecker;
import org.audiveris.omr.sheet.vector.VectorSymbols;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.ClefInter;
import org.audiveris.omr.sig.inter.DynamicsInter;
import org.audiveris.omr.sig.inter.FermataInter;
import org.audiveris.omr.sig.inter.FlagInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.inter.OrnamentInter;
import org.audiveris.omr.sig.inter.PedalInter;
import org.audiveris.omr.sig.inter.RestInter;
import org.audiveris.omr.sig.inter.SmallChordInter;
import org.audiveris.omr.sig.inter.StemInter;
import org.audiveris.omr.sig.inter.TimeCustomInter;
import org.audiveris.omr.sig.inter.TupletInter;
import org.audiveris.omr.sig.relation.BeamStemRelation;
import org.audiveris.omr.sig.relation.Exclusion;
import org.audiveris.omr.sig.relation.FlagStemRelation;
import org.audiveris.omr.sig.relation.HeadStemRelation;
import org.audiveris.omr.sig.relation.NoExclusion;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.util.Dumping;
import org.audiveris.omr.util.Navigable;
import org.audiveris.omr.util.StopWatch;

import ij.process.ByteProcessor;

import org.jgrapht.alg.connectivity.ConnectivityInspector;
import org.jgrapht.graph.SimpleGraph;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Class <code>SymbolsBuilder</code> is in charge, at system level, of retrieving all
 * possible symbols interpretations.
 *
 * @author Hervé Bitteur
 */
public class SymbolsBuilder
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(SymbolsBuilder.class);

    //~ Instance fields ----------------------------------------------------------------------------

    /** The dedicated system. */
    @Navigable(false)
    private final SystemInfo system;

    /** The related sheet. */
    @Navigable(false)
    private final Sheet sheet;

    /** Shape classifier to use. */
    private final Classifier classifier = ShapeClassifier.getInstance();

    /** Companion factory for symbols inters. */
    private final InterFactory factory;

    /** Areas where fine glyphs may be needed. */
    private final List<Rectangle> fineBoxes = new ArrayList<>();

    /** System heads, by abscissa, to read accidentals before them. Lazily built. */
    private List<Inter> systemHeads;

    /** Scale-dependent global constants. */
    private final Parameters params;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new SymbolsBuilder object.
     *
     * @param system  the dedicated system
     * @param factory the dedicated symbol factory
     */
    public SymbolsBuilder (SystemInfo system,
                           InterFactory factory)
    {
        this.system = system;
        this.factory = factory;

        sheet = system.getSheet();

        params = new Parameters(sheet.getScale());
    }

    //~ Methods ------------------------------------------------------------------------------------

    //--------------//
    // buildSymbols //
    //--------------//
    /**
     * Find all possible interpretations of symbols composed from available system glyphs.
     * <p>
     * <b>Synopsis:</b>
     * <ol>
     * <li>retrieveFineBoxes() // Retrieve areas around small chords
     * <li>getSymbolsGlyphs() // Retrieve all glyphs usable for symbols
     * <li>buildLinks() // Build graph with distances
     * <li>processClusters(): // Group connected glyphs into clusters
     * <ol>
     * <li>FOREACH cluster of connected glyphs:
     * <ol>
     * <li>cluster.decompose() // Decompose cluster into all subsets
     * <li>FOREACH subset process(subset):
     * <ol>
     * <li>build compound glyph // Build one compound glyph per subset
     * <li>evaluateGlyph(compound) // Run shape classifier on compound
     * <li>FOREACH acceptable evaluation:
     * <ol>
     * <li>interFactory.create(eval, glyph) // Create inter(s) related to evaluation
     * </ol>
     * </ol>
     * </ol>
     * </ol>
     * </ol>
     *
     * @param optionalsMap the optional (weak) glyphs per system
     */
    public void buildSymbols (Map<SystemInfo, List<Glyph>> optionalsMap)
    {
        final StopWatch watch = new StopWatch("buildSymbols system #" + system.getId());
        logger.debug("System#{} buildSymbols", system.getId());

        // Identify areas for fine glyphs
        watch.start("retrieveFineBoxes");
        retrieveFineBoxes();

        // Retrieve all candidate glyphs
        watch.start("getSymbolsGlyphs");

        final List<Glyph> glyphs = getSymbolsGlyphs(optionalsMap);

        // Formalize glyphs relationships in a system-level graph
        watch.start("buildLinks");

        final SimpleGraph<Glyph, GlyphLink> systemGraph = Glyphs.buildLinks(glyphs, params.maxGap);

        // Process all sets of connected glyphs
        watch.start("processClusters");
        processClusters(systemGraph);

        // Tuplet numbers the PDF draws where none was read
        watch.start("addDrawnTuplets");
        addDrawnTuplets();

        watch.start("dropPoorTuplets");
        dropPoorTuplets();

        watch.start("addDrawnOrnaments");
        addDrawnOrnaments();

        watch.start("dropLettersReadAsDynamics");
        dropLettersReadAsDynamics();

        watch.start("checkDrawnDynamics");
        checkDrawnDynamics();

        watch.start("addDrawnFermatas");
        addDrawnFermatas();

        watch.start("addDrawnPedals");
        addDrawnPedals();

        watch.start("addDrawnFlags");
        addDrawnFlags();

        watch.start("addDrawnClefChanges");
        addDrawnClefChanges();

        watch.start("addDrawnRests");
        addDrawnRests();

        if (constants.printWatch.isSet()) {
            watch.print();
        }
    }

    //---------------------------//
    // dropLettersReadAsDynamics //
    //---------------------------//
    /**
     * Drop the dynamics marks that are in fact letters of a word the OCR did not read, as the first
     * one of "dim." or "poco", or two in the middle of "sempre".
     * <p>
     * Letters are narrower than a mark and have another letter beside them. Two letters read as a
     * single one, as the "re" of "cresc.", are flatter than a mark.
     * <p>
     * A whole or half rest read on the same letters, perhaps with the next one, is dropped as well,
     * unless it is a solid block: a true half rest and its dot may be read as a flat letter
     * (Liszt's second Ballade, pages 2 and 5).
     */
    private void dropLettersReadAsDynamics ()
    {
        final Scale scale = sheet.getScale();
        final List<Inter> rests = system.getSig().inters(
                inter -> (inter.getShape() == Shape.WHOLE_REST)
                        || (inter.getShape() == Shape.HALF_REST));

        for (Inter inter : system.getSig().inters(DynamicsInter.class)) {
            if (inter.getGlyph() == null) {
                continue;
            }

            final Rectangle box = inter.getBounds();
            final boolean flat = box.height < (constants.minSingleMarkRatio.getValue() * box.width);
            final boolean isLetter = switch (inter.getShape()) {
            case DYNAMICS_P -> flat //
                    || ((box.width < scale.toPixels(constants.maxLetterAsP)) //
                            && hasLetterBeside(box));
            case DYNAMICS_F -> flat;
            case DYNAMICS_PP -> (box.width < scale.toPixels(constants.maxLettersAsPP)) //
                    && hasLetterBeside(box);
            case DYNAMICS_MP -> (box.width < scale.toPixels(constants.maxLettersAsMP)) //
                    && hasLetterBeside(box);
            default -> false;
            };

            if (isLetter) {
                logger.debug("Letter read as {}", inter);
                inter.remove();

                for (Inter rest : rests) {
                    final Rectangle common = rest.getBounds().intersection(box);

                    if (!rest.isRemoved() && !isSolid(rest) && !common.isEmpty() && ((2
                            * common.width
                            * common.height) > (box.width * box.height))) {
                        rest.remove();
                    }
                }
            }
        }
    }

    //---------//
    // isSolid //
    //---------//
    /**
     * Report whether a whole or half rest is filled with ink, as no letter is.
     *
     * @param rest the rest to check
     * @return true if so
     */
    private boolean isSolid (Inter rest)
    {
        final Glyph glyph = rest.getGlyph();

        if (glyph == null) {
            return false;
        }

        return glyph.getWeight() >= (constants.minRestFilling.getValue() * glyph.getWidth()
                * glyph.getHeight());
    }

    //-----------------//
    // hasLetterBeside //
    //-----------------//
    /**
     * Report whether there is ink of the size of a letter just beside the provided box.
     *
     * @param box the box to look around
     * @return true if so
     */
    private boolean hasLetterBeside (Rectangle box)
    {
        final ByteProcessor source = sheet.getPicture().getSource(Picture.SourceKey.BINARY);

        if (source == null) {
            return false;
        }

        final Scale scale = sheet.getScale();
        final int dx = scale.toPixels(constants.letterMarginX);
        final int dy = scale.toPixels(constants.letterMarginY);
        final Rectangle roi = new Rectangle(
                box.x - dx,
                box.y - dy,
                box.width + (2 * dx),
                box.height + (2 * dy)).intersection(
                        new Rectangle(0, 0, source.getWidth(), source.getHeight()));
        final ByteProcessor buf = new ByteProcessor(roi.width, roi.height);

        for (int y = 0; y < roi.height; y++) {
            for (int x = 0; x < roi.width; x++) {
                buf.set(x, y, source.get(roi.x + x, roi.y + y));
            }
        }

        final RunTable table = new RunTableFactory(Orientation.VERTICAL).createTable(buf);
        final int minHeight = scale.toPixels(constants.minLetterHeight);
        final int maxHeight = scale.toPixels(constants.maxLetterHeight);
        final int maxWidth = scale.toPixels(constants.maxNextLetterWidth);
        final int maxGap = scale.toPixels(constants.maxLetterGap);
        final double center = box.getCenterX();
        final int wide = scale.toPixels(constants.maxLetterAsP);

        for (Glyph glyph : GlyphFactory.buildGlyphs(table, roi.getLocation())) {
            final Rectangle b = glyph.getBounds();

            if ((b.height < minHeight) || (b.height > maxHeight) || (b.width > maxWidth)
                    || ((2 * (Math.min(b.y + b.height, box.y + box.height) //
                            - Math.max(b.y, box.y))) < b.height)) {
                continue; // Not of the size of a letter, or not on the same line
            }

            if (((b.x < center) && ((b.x + b.width) > center)) //
                    || ((box.width > wide) && (b.getCenterX() > box.x) //
                            && (b.getCenterX() < (box.x + box.width)))) {
                continue; // The sign itself, or one of its two letters
            }

            final int gap = (b.getCenterX() > center) ? (b.x - (box.x + box.width))
                    : (box.x - (b.x + b.width));

            if (gap <= maxGap) {
                return true;
            }
        }

        return false;
    }

    //---------------//
    // evaluateGlyph //
    //---------------//
    /**
     * Evaluate a provided glyph and create all acceptable inter instances.
     *
     * @param glyph the glyph to evaluate
     */
    private void evaluateGlyph (Glyph glyph)
    {
        evaluateGlyph(glyph, false);
    }

    //---------------//
    // evaluateGlyph //
    //---------------//
    /**
     * Evaluate a provided glyph and create all acceptable inter instances.
     *
     * @param glyph    the glyph to evaluate
     * @param dotsOnly true to read the glyph only as a dot, when the classifier sees a dot first
     */
    private void evaluateGlyph (Glyph glyph,
                                boolean dotsOnly)
    {
        if (glyph.getId() == 0) {
            glyph = sheet.getGlyphIndex().registerOriginal(glyph);
        }

        logger.debug("evaluateGlyph on {}", glyph);

        if (glyph.isVip()) {
            logger.info("VIP evaluateGlyph on {}", glyph);
        }

        final Point2D center = glyph.getCenter2D();
        final Staff closestStaff = system.getClosestStaff(center); // Just an indication!

        if (closestStaff == null) {
            return;
        }

        Evaluation[] evals = classifier.evaluate(
                glyph,
                system,
                constants.maxEvaluationCount.getValue(),
                Grades.symbolMinGrade,
                EnumSet.of(Classifier.Condition.CHECKED));

        // A dot touching a staff line keeps the piece of line it touches: weigh it without
        if ((evals.length > 0) && (evals[0].shape == Shape.DOT_set)
                && (evals[0].grade < constants.maxLineDotGrade.getValue())) {
            final Glyph trimmed = trimStaffLine(glyph, closestStaff);

            if (trimmed != null) {
                final Evaluation[] trimmedEvals = classifier.evaluate(
                        trimmed,
                        system,
                        constants.maxEvaluationCount.getValue(),
                        Grades.symbolMinGrade,
                        EnumSet.of(Classifier.Condition.CHECKED));

                if ((trimmedEvals.length > 0) && (trimmedEvals[0].shape == Shape.DOT_set)
                        && (trimmedEvals[0].grade > evals[0].grade)) {
                    logger.debug("{} read without staff line as {}", glyph, trimmedEvals[0]);
                    glyph = sheet.getGlyphIndex().registerOriginal(trimmed);
                    evals = trimmedEvals;
                }
            }
        }

        if (dotsOnly) {
            if ((evals.length == 0) || (evals[0].shape != Shape.DOT_set)) {
                return;
            }

            // A dot is round: a dash of an ottava line is not
            final Rectangle box = glyph.getBounds();
            final double ratio = (double) Math.min(box.width, box.height)
                    / Math.max(box.width, box.height);

            if (ratio < constants.minLightDotRatio.getValue()) {
                return;
            }

            // A piece of a head, cut off by a staff line, lies right above or below the head
            final int interline = sheet.getInterline();

            for (Inter head : system.getSig().inters(HeadInter.class)) {
                final Rectangle headBox = head.getBounds();

                if ((box.x < (headBox.x + headBox.width)) && (headBox.x < (box.x + box.width))) {
                    final int dy = Math.max(headBox.y - (box.y + box.height), box.y
                            - (headBox.y + headBox.height));

                    if (dy < interline) {
                        return;
                    }
                }
            }

            // Only as an augmentation dot: a light part read as staccato would compete with it
            factory.createAugmentationDotCandidate(evals[0], glyph, closestStaff);

            return;
        }

        // A double sharp the classifier scores too low, often cut in two by a staff line on a
        // scan, is read from its shape
        if (isDoubleSharpShaped(glyph)) {
            evals = withDoubleSharp(evals);
        }
        // An accidental right before a head, at its height, is read even with a poor match
        evals = withAlterBeforeHead(glyph, closestStaff, evals);
        // A flag of two or three strokes that the classifier scores too low on a scan is read
        // from its strokes
        evals = withCountedFlag(glyph, closestStaff, evals);
        // A flag whose tail end touches a dot is read too poorly to be kept: it is read again
        // without the dot, and the dot on its own (Bach's first prelude of the WTC on a scan, bar
        // 28: the flag of a dotted eighth runs into its dot)
        if (isPoorFlag(evals)) {
            final Glyph[] parts = splitTailDot(glyph, evals[0].shape, closestStaff);

            if (parts != null) {
                final Evaluation[] flagEvals = classifier.evaluate(
                        parts[0],
                        system,
                        constants.maxEvaluationCount.getValue(),
                        Grades.symbolMinGrade,
                        EnumSet.of(Classifier.Condition.CHECKED));

                if ((flagEvals.length > 0) && (flagEvals[0].shape == evals[0].shape)
                        && (flagEvals[0].grade >= constants.minFlagGrade.getValue())) {
                    logger.debug("{} read as {} with a dot stuck at its end", glyph, flagEvals[0]);
                    evaluateGlyph(parts[0]);
                    evaluateGlyph(parts[1]);

                    return;
                }
            }
        }

        // A flag the PDF draws there is proposed, from its own pixels, when the classifier proposes
        // no flag for the glyph and none is there yet: it may score a plain flag too low to keep it
        final Map.Entry<Shape, Glyph> drawnFlag = isFlagged(glyph, evals) ? null
                : VectorChecker.drawnFlag(glyph, system);

        if (drawnFlag != null) {
            final Evaluation flagEval = new Evaluation(
                    drawnFlag.getKey(),
                    constants.drawnFlagGrade.getValue());
            final Inter flag = factory.create(flagEval, drawnFlag.getValue(), closestStaff);

            if (flag != null) {
                logger.debug("{} read from the PDF", flag);
            }
        }

        // A time signature the PDF draws there replaces any the classifier proposes. One with no
        // predefined shape, as the 3/2 of Brahms' Sapphic Ode, is read as a custom one: the
        // classifier knows no 3/2, and takes it for 3/4
        final TimeRational drawnRational = VectorChecker.drawnTimeRational(glyph, system);
        final Shape drawnTime = (drawnRational != null) ? VectorChecker.timeShape(drawnRational)
                : null;

        if (drawnRational != null) {
            final List<Evaluation> kept = new ArrayList<>();

            for (Evaluation eval : evals) {
                if (!ShapeSet.WholeTimes.contains(eval.shape)) {
                    kept.add(eval);
                }
            }

            if (drawnTime != null) {
                kept.add(0, new Evaluation(drawnTime, constants.drawnTimeGrade.getValue()));
            }

            evals = kept.toArray(Evaluation[]::new);
        }

        // Create one interpretation for each acceptable evaluation
        final SIGraph sig = system.getSig();
        final List<Inter> createdInters = new ArrayList<>();

        if ((drawnRational != null) && (drawnTime == null)) {
            final TimeCustomInter time = new TimeCustomInter(
                    drawnRational.num,
                    drawnRational.den,
                    constants.drawnTimeGrade.getValue());
            time.setGlyph(glyph);
            time.setBounds(glyph.getBounds());
            time.setStaff(closestStaff);
            sig.addVertex(time);
            createdInters.add(time);
        }

        // On a scan, the classifier scores an eighth or 32nd rest too low to be kept, sometimes
        // below the minimum grade, though it is its first choice: one with the dimensions of such
        // a rest, within its staff, is kept
        final Shape scannedRest = scannedRestShape(glyph, closestStaff);

        if ((scannedRest != null) && ((evals.length == 0) || ((evals[0].shape == scannedRest)
                && (evals[0].grade < constants.scannedRestGrade.getValue())))) {
            final Evaluation[] firsts = (evals.length > 0) ? evals
                    : classifier.evaluate(
                            glyph,
                            system,
                            1,
                            0.0,
                            EnumSet.of(Classifier.Condition.CHECKED));

            if ((firsts.length > 0) && (firsts[0].shape == scannedRest)) {
                final Evaluation rest = new Evaluation(
                        scannedRest,
                        constants.scannedRestGrade.getValue());

                if (evals.length > 0) {
                    evals = evals.clone();
                    evals[0] = rest;
                } else {
                    evals = new Evaluation[]{rest};
                }
            }
        }

        // Likewise, a trill on a scan is the first choice of the classifier, with a grade too low
        if (((evals.length == 0) || ((evals[0].shape == Shape.TR)
                && (evals[0].grade < constants.scannedTrillGrade.getValue())))
                && hasScannedTrillSize(glyph, closestStaff)
                && !hasLetterBeside(glyph.getBounds())) {
            final Evaluation[] firsts = classifier.evaluate(
                    glyph,
                    system,
                    1,
                    constants.minScannedTrillGrade.getValue(),
                    EnumSet.of(Classifier.Condition.CHECKED));

            if ((firsts.length > 0) && (firsts[0].shape == Shape.TR)) {
                evals = new Evaluation[]{new Evaluation(
                        Shape.TR,
                        constants.scannedTrillGrade.getValue())};
            }
        }

        final Shape clefChange = isTrebleClefChange(glyph, closestStaff) ? Shape.G_CLEF_SMALL
                : isBassClefChange(glyph, closestStaff, evals) ? Shape.F_CLEF_SMALL
                : drawnClefChange(glyph, closestStaff, evals);

        if (clefChange != null) {
            final Inter clef = ClefInter.createValid(
                    glyph,
                    clefChange,
                    constants.clefChangeGrade.getValue(),
                    closestStaff);

            if (clef != null) {
                sig.addVertex(clef);
                createdInters.add(clef);
            }
        }

        for (Evaluation eval : evals) {
            try {
                final Inter created = factory.create(eval, glyph, closestStaff);

                if (created != null) {
                    // Set exclusion with all competitors already created for the same glyph
                    for (Inter other : createdInters) {
                        sig.insertExclusion(other, created, Exclusion.ExclusionCause.OVERLAP);
                    }

                    createdInters.add(created);
                }
            } catch (Exception ex) {
                logger.warn("Error in glyph evaluation " + ex, ex);
            }
        }
    }

    //-----------------//
    // addDrawnTuplets //
    //-----------------//
    /**
     * Propose the tuplet numbers a PDF draws where no tuplet sign was read, each made of the
     * pixels within its digit: the digit often touches the bracket of the tuplet, and the
     * glyph of both is no tuplet sign to the classifier. A sign already read there is
     * confirmed, and one read on a fingering digit is removed.
     */
    private void addDrawnTuplets ()
    {
        final int margin = sheet.getInterline() / 2;

        // A tuplet sign read on a fingering digit the PDF draws is that digit, and one read
        // where LilyPond draws no tuplet number is a piece of something else
        for (Inter tuplet : system.getSig().inters(TupletInter.class)) {
            if (VectorChecker.isOnFingering(tuplet)) {
                logger.debug("{} is a fingering", tuplet);
                tuplet.remove();
            } else if (VectorChecker.isUndrawnTuplet(tuplet)) {
                logger.debug("{} not drawn by the PDF", tuplet);
                tuplet.remove();
            }
        }

        for (Map.Entry<Glyph, VectorSymbols.Kind> entry : VectorChecker.drawnTuplets(system)
                .entrySet()) {
            final Glyph glyph = entry.getKey();
            final Rectangle around = glyph.getBounds();
            around.grow(margin, margin);

            // A sign already there is confirmed: a weak one is dropped when tuplets get linked
            final List<Inter> there = system.getSig().inters(TupletInter.class).stream().filter(
                    t -> t.getBounds().intersects(around)).toList();

            if (!there.isEmpty()) {
                for (Inter t : there) {
                    t.setGrade(Math.max(t.getGrade(), constants.drawnTupletGrade.getValue()));
                }

                continue;
            }

            final Staff staff = system.getClosestStaff(glyph.getCenter2D());

            if (staff == null) {
                continue;
            }

            final Shape shape = (entry.getValue() == VectorSymbols.Kind.TUPLET_6)
                    ? Shape.TUPLET_SIX
                    : Shape.TUPLET_THREE;
            final Inter tuplet = factory.create(
                    new Evaluation(shape, constants.drawnTupletGrade.getValue()),
                    glyph,
                    staff);

            if (tuplet != null) {
                logger.debug("{} read from the PDF", tuplet);
            }
        }
    }

    //-----------------//
    // dropPoorTuplets //
    //-----------------//
    /**
     * Remove the tuplet signs read with a poor grade and not confirmed by the PDF.
     * <p>
     * On a scan, the end of a slur or a letter of a direction ("tenuto", "cresc.") can be read
     * as a weak 3 or 6, which then gives its chords a wrong duration. A real tuplet number is
     * read with a better grade, or drawn by the PDF.
     */
    private void dropPoorTuplets ()
    {
        final double minGrade = constants.minTupletGrade.getValue();

        for (Inter tuplet : system.getSig().inters(TupletInter.class)) {
            if (tuplet.getGrade() < minGrade) {
                logger.debug("Poor {}", tuplet);
                tuplet.remove();
            }
        }
    }

    //----------------//
    // addDrawnPedals //
    //----------------//
    /**
     * Propose the pedal marks a PDF draws where none was read, and give a mark read as the
     * other one the drawn shape: a "Ped." missed, or taken for the asterisk that releases the
     * pedal, leaves a whole passage played without it.
     */
    private void addDrawnPedals ()
    {
        for (Map.Entry<Glyph, VectorSymbols.Kind> entry : VectorChecker.drawnPedals(system)
                .entrySet()) {
            final Glyph glyph = entry.getKey();
            final Rectangle box = glyph.getBounds();
            final Shape shape = (entry.getValue() == VectorSymbols.Kind.PEDAL_DOWN)
                    ? Shape.PEDAL_MARK
                    : Shape.PEDAL_UP_MARK;
            final List<Inter> there = system.getSig().inters(PedalInter.class).stream().filter(
                    p -> p.getBounds().intersects(box)).toList();

            // One read there is confirmed: a weak one is purged otherwise
            final List<Inter> right = there.stream().filter(p -> p.getShape() == shape)
                    .toList();

            if (!right.isEmpty()) {
                for (Inter p : right) {
                    p.setGrade(Math.max(p.getGrade(), constants.drawnPedalGrade.getValue()));
                }

                continue;
            }

            for (Inter wrong : there) {
                logger.debug("{} drawn as {}", wrong, shape);
                wrong.remove();
            }

            final Staff staff = system.getClosestStaff(glyph.getCenter2D());

            if (staff == null) {
                continue;
            }

            final Inter pedal = factory.create(
                    new Evaluation(shape, constants.drawnPedalGrade.getValue()),
                    glyph,
                    staff);

            if (pedal != null) {
                logger.debug("{} read from the PDF", pedal);
            }
        }
    }

    //---------------//
    // addDrawnRests //
    //---------------//
    /**
     * Propose the rests a PDF draws where none was read. A rest close to a note of the other
     * voice, as the quarter rests under the half notes of Liszt's first Consolation, may be
     * taken in a glyph of its own with it: the notes that follow then start a beat early, and
     * the rhythm comes out wrong.
     * <p>
     * Only a rest read of the drawn shape counts as read there. A 16th rest drawn right under a
     * beam, as in the left hand of bar 200 of Liszt's second Ballade, has its lower hook
     * clipped and is read as an eighth rest: the vector check later removes that rest, and the
     * drawn one must be there to take its place.
     */
    private void addDrawnRests ()
    {
        final List<Inter> rests = system.getSig().inters(RestInter.class);

        for (Shape shape : new Shape[] {
                Shape.WHOLE_REST,
                Shape.HALF_REST,
                Shape.QUARTER_REST,
                Shape.EIGHTH_REST,
                Shape.ONE_16TH_REST,
                Shape.ONE_32ND_REST,
                Shape.ONE_64TH_REST }) {
            final List<Rectangle> known = new ArrayList<>();

            for (Inter rest : rests) {
                if (rest.getShape() == shape) {
                    known.add(rest.getBounds());
                }
            }

            for (Glyph glyph : VectorChecker.missedGlyphs(system, shape, known)) {
                final Staff staff = system.getClosestStaff(glyph.getCenter2D());

                if (staff == null) {
                    continue;
                }

                final Inter rest = factory.create(
                        new Evaluation(shape, constants.drawnRestGrade.getValue()),
                        glyph,
                        staff);

                if (rest != null) {
                    logger.debug("{} read from the PDF", rest);
                }
            }
        }
    }

    //---------------------//
    // addDrawnClefChanges //
    //---------------------//
    /**
     * Propose the clef changes a PDF draws where no clef was read. The curl of a small clef
     * may be taken for hollow heads and its line for their stem, and its pixels never make a
     * glyph of their own, as at the clef changes of the left hand of Liszt's third
     * Consolation: the clef is read from its own pixels, and the pieces give way to it.
     */
    private void addDrawnClefChanges ()
    {
        for (Map.Entry<Glyph, Shape> entry : VectorChecker.drawnClefs(system).entrySet()) {
            final Glyph glyph = entry.getKey();
            final Staff staff = system.getClosestStaff(glyph.getCenter2D());

            if ((staff == null) || (glyph.getLeft() <= staff.getHeaderStop())) {
                continue;
            }

            final Rectangle box = glyph.getBounds();

            if (system.getSig().inters(ClefInter.class).stream().anyMatch(c -> c.getBounds()
                    .intersects(box))) {
                continue;
            }

            final Inter clef = ClefInter.createValid(
                    glyph,
                    entry.getValue(),
                    constants.clefChangeGrade.getValue(),
                    staff);

            if (clef != null) {
                system.getSig().addVertex(clef);
                logger.debug("{} read from the PDF", clef);
            }
        }
    }

    //---------------//
    // addDrawnFlags //
    //---------------//
    /**
     * Propose the flags a PDF draws where none was read. Two voices of one staff may put their
     * stems side by side, as Bach's Chaconne does, and the flags of both make one glyph, read as
     * one flag: the other note was played twice as long.
     */
    private void addDrawnFlags ()
    {
        for (Map.Entry<Glyph, Shape> entry : VectorChecker.drawnFlags(system).entrySet()) {
            final Glyph glyph = entry.getKey();
            final Rectangle box = glyph.getBounds();
            final double area = box.getWidth() * box.getHeight();

            if (system.getSig().inters(FlagInter.class).stream().anyMatch(f -> {
                final Rectangle common = f.getBounds().intersection(box);

                return !common.isEmpty() && ((common.getWidth() * common.getHeight()) >= (area
                        / 2));
            })) {
                continue;
            }

            final Staff staff = system.getClosestStaff(glyph.getCenter2D());

            if (staff == null) {
                continue;
            }

            final Inter flag = factory.create(
                    new Evaluation(entry.getValue(), constants.drawnFlagGrade.getValue()),
                    glyph,
                    staff);

            if (flag == null) {
                continue;
            }

            logger.debug("{} read from the PDF", flag);

            // The drawn flag may cross the stem of the other voice, or the flag read on it, and
            // the pixels of its box take in the end of a short stem's head: they are drawn too,
            // and none must exclude it
            final SIGraph sig = system.getSig();
            final Set<Inter> stems = stemsOf(flag);
            final List<Inter> neighbors = new ArrayList<>(sig.inters(StemInter.class));
            neighbors.addAll(sig.inters(FlagInter.class));
            neighbors.addAll(sig.inters(HeadInter.class));

            for (Inter other : neighbors) {
                if ((other == flag) || stems.contains(other) || !other.getBounds().intersects(
                        flag.getBounds()) || ((other instanceof FlagInter) && !Collections
                                .disjoint(stems, stemsOf(other)))) {
                    continue;
                }

                Relation exclusion;

                while ((exclusion = sig.getExclusion(flag, other)) != null) {
                    sig.removeEdge(exclusion);
                }

                if (!sig.containsEdge(flag, other) && !sig.containsEdge(other, flag)) {
                    sig.addEdge(flag, other, new NoExclusion());
                }
            }
        }
    }

    private Set<Inter> stemsOf (Inter flag)
    {
        final SIGraph sig = system.getSig();
        final Set<Inter> stems = new LinkedHashSet<>();

        for (Relation rel : sig.getRelations(flag, FlagStemRelation.class)) {
            stems.add(sig.getOppositeInter(flag, rel));
        }

        return stems;
    }

    //------------------//
    // addDrawnFermatas //
    //------------------//
    /**
     * Propose the fermatas a PDF draws where none was read: the arc and its dot, close to a
     * note or a barline, are often taken for something else.
     */
    private void addDrawnFermatas ()
    {
        final int margin = sheet.getInterline() / 2;

        for (Glyph glyph : VectorChecker.drawnFermatas(system)) {
            final Rectangle around = glyph.getBounds();
            around.grow(margin, margin);

            if (system.getSig().inters(FermataInter.class).stream().anyMatch(f -> f.getBounds()
                    .intersects(around))) {
                continue;
            }

            final Point2D center = glyph.getCenter2D();
            final Staff staff = system.getClosestStaff(center);

            if (staff == null) {
                continue;
            }

            // Above its staff, the arc opens down; below, it opens up
            final Shape shape = (center.getY() < staff.getMidLine().yAt(center.getX()))
                    ? Shape.FERMATA
                    : Shape.FERMATA_BELOW;
            final Inter fermata = factory.create(
                    new Evaluation(shape, constants.drawnFermataGrade.getValue()),
                    glyph,
                    staff);

            if (fermata != null) {
                logger.debug("{} read from the PDF", fermata);
            }
        }
    }

    //--------------------//
    // checkDrawnDynamics //
    //--------------------//
    /**
     * Check the dynamics against those a PDF draws letter by letter: a dynamic read where none
     * is drawn goes, one read as another, a "pp" for a "p", say, is read as the drawn one, and
     * one drawn but not read is proposed. Nothing is done where the PDF draws no dynamic this
     * way, since it may draw them with a text font.
     */
    private void checkDrawnDynamics ()
    {
        final Map<Glyph, String> words = VectorChecker.drawnDynamics(system);

        if (words.isEmpty()) {
            return;
        }

        final int margin = sheet.getInterline() / 4;
        final Set<Glyph> read = new HashSet<>();

        for (Inter inter : system.getSig().inters(DynamicsInter.class)) {
            final Rectangle box = inter.getBounds();
            box.grow(margin, margin);

            final Glyph word = words.keySet().stream().filter(g -> g.getBounds().intersects(box))
                    .findFirst().orElse(null);

            if (word == null) {
                logger.debug("{} not drawn by the PDF", inter);
                inter.remove();
                continue;
            }

            read.add(word);

            final Shape drawn = dynamicsShape(words.get(word));

            if ((drawn != null) && (drawn != inter.getShape()) && (inter.getGlyph() != null)) {
                logger.debug("{} drawn as {}", inter, drawn);
                inter.remove();
                createDynamics(drawn, inter.getGlyph());
            }
        }

        // A drawn one not read is proposed, unless its pixels touch a note: they would take
        // part of the head or stem, and the dynamic could exclude it
        final List<Inter> notes = system.getSig().inters(HeadInter.class);
        notes.addAll(system.getSig().inters(StemInter.class));

        for (Map.Entry<Glyph, String> entry : words.entrySet()) {
            final Shape drawn = dynamicsShape(entry.getValue());
            final Rectangle box = entry.getKey().getBounds();

            if (!read.contains(entry.getKey()) && (drawn != null) && notes.stream().noneMatch(
                    n -> n.getBounds().intersects(box))) {
                createDynamics(drawn, entry.getKey());
            }
        }
    }

    private void createDynamics (Shape shape,
                                 Glyph glyph)
    {
        final Staff staff = system.getClosestStaff(glyph.getCenter2D());

        if (staff != null) {
            final Inter dynamics = factory.create(
                    new Evaluation(shape, constants.drawnDynamicsGrade.getValue()),
                    glyph,
                    staff);
            logger.debug("{} read from the PDF", dynamics);
        }
    }

    /** The shape of a drawn dynamic, from its letters, or null if not one we handle. */
    private static Shape dynamicsShape (String letters)
    {
        try {
            return Shape.valueOf("DYNAMICS_" + letters.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    //-------------------//
    // addDrawnOrnaments //
    //-------------------//
    /**
     * Propose the ornaments a PDF draws where none was read: the small sign of a trill or a
     * mordent above a note is often missed, and the note is played plain. A sign already read
     * there is confirmed.
     */
    private void addDrawnOrnaments ()
    {
        final int margin = sheet.getInterline() / 2;

        for (Map.Entry<Glyph, VectorSymbols.Kind> entry : VectorChecker.drawnOrnaments(system)
                .entrySet()) {
            final Glyph glyph = entry.getKey();
            final Rectangle around = glyph.getBounds();
            around.grow(margin, margin);

            final List<Inter> there = system.getSig().inters(OrnamentInter.class).stream()
                    .filter(o -> o.getBounds().intersects(around)).toList();

            if (!there.isEmpty()) {
                for (Inter o : there) {
                    o.setGrade(Math.max(o.getGrade(), constants.drawnOrnamentGrade.getValue()));
                }

                continue;
            }

            final Staff staff = system.getClosestStaff(glyph.getCenter2D());

            if (staff == null) {
                continue;
            }

            final Shape shape = VectorChecker.ornamentShape(entry.getValue());
            final Inter ornament = factory.create(
                    new Evaluation(shape, constants.drawnOrnamentGrade.getValue()),
                    glyph,
                    staff);

            if (ornament != null) {
                logger.debug("{} read from the PDF", ornament);
            }
        }
    }

    //---------------------//
    // withAlterBeforeHead //
    //---------------------//
    /**
     * Propose an accidental the classifier prefers, but scores too low to propose, when the
     * glyph lies right before a good head, at the height the accidental would alter.
     * <p>
     * On a scan, staff lines and ledgers cut through accidentals: the sharp of a B sharp in
     * Chopin's Fantaisie-Impromptu, crossed by a ledger, is matched at .14 only, and its strokes
     * are read as two hollow heads on a stem instead. Where it is placed tells what it is.
     *
     * @param glyph the glyph to check
     * @param staff the closest staff
     * @param evals the evaluations proposed so far
     * @return the evaluations, the accidental first if proposed
     */
    private Evaluation[] withAlterBeforeHead (Glyph glyph,
                                              Staff staff,
                                              Evaluation[] evals)
    {
        // An accidental already proposed may be too weak to beat the heads its strokes make
        for (Evaluation eval : evals) {
            if (ShapeSet.Accidentals.contains(eval.shape) && (eval.grade >= constants
                    .alterBeforeHeadGrade.getValue())) {
                return evals;
            }
        }

        // A vector PDF tells where it draws accidentals: an arpeggio wiggle before a chord can
        // match a sharp as well (Debussy's second Arabesque bar 11, at .16)
        if (VectorChecker.drawsNoAccidental(glyph, system.getSheet())) {
            return evals;
        }

        final int interline = staff.getSpecificInterline();
        final Rectangle box = glyph.getBounds();

        if ((box.height < (constants.minAlterHeight.getValue() * interline))
                || (box.height > (constants.maxAlterHeight.getValue() * interline))
                || (box.width > (constants.maxAlterWidth.getValue() * interline))) {
            return evals;
        }

        Evaluation best = null;

        for (Evaluation eval : classifier.getNaturalEvaluations(glyph, interline)) {
            if ((best == null) || (eval.grade > best.grade)) {
                best = eval;
            }
        }

        if ((best == null) || (best.grade < constants.minAlterBeforeHeadGrade.getValue())
                || ((best.shape != Shape.SHARP) && (best.shape != Shape.FLAT)
                        && (best.shape != Shape.NATURAL))) {
            return evals;
        }

        // Where the accidental alters: its middle, or the middle of a flat's bowl
        final double alterY = (best.shape == Shape.FLAT) ? (box.y + (0.75 * box.height))
                : (box.y + (0.5 * box.height));
        final int right = box.x + box.width;
        final double minX = right - (constants.maxAlterHeadOverlap.getValue() * interline);
        final double maxX = right + (constants.maxAlterHeadGap.getValue() * interline);
        final double maxDy = constants.maxAlterHeadDy.getValue() * interline;

        if (systemHeads == null) {
            systemHeads = system.getSig().inters(HeadInter.class);
            Collections.sort(systemHeads, Inters.byAbscissa);
        }

        for (Inter head : systemHeads) {
            final Rectangle hb = head.getBounds();

            if (hb.x > maxX) {
                break;
            }

            if ((hb.x < minX) || head.isRemoved()
                    || (head.getGrade() < constants.minAlterHeadGrade.getValue())) {
                continue;
            }

            if (Math.abs((hb.y + (0.5 * hb.height)) - alterY) <= maxDy) {
                logger.debug("{} read as {} before {}", glyph, best, head);

                final List<Evaluation> list = new ArrayList<>();
                list.add(new Evaluation(best.shape, constants.alterBeforeHeadGrade.getValue()));

                for (Evaluation eval : evals) {
                    if (eval.shape != best.shape) {
                        list.add(eval);
                    }
                }

                return list.toArray(Evaluation[]::new);
            }
        }

        return evals;
    }

    //-----------------//
    // withCountedFlag //
    //-----------------//
    /**
     * Propose, for a glyph on a scan at the free end of a stem, the flag of as many strokes
     * as the glyph shows, when the classifier proposes no flag for it.
     * <p>
     * The classifier scores the flags of two or more strokes of some engravings poorly: none of
     * the 43 upward triple flags of the scanned Toccata in D minor of Bach is read, nor about a
     * third of the downward ones, so these 32nd notes become quarter notes. Such a flag is a stack
     * of slanted strokes on the right of a stem end, which no beam reaches: a vertical line
     * through its middle crosses each stroke once.
     * <p>
     * Four strokes are not counted: no scanned classic has a 64th flag, and a single flag that
     * touches a fingering below it can show four.
     *
     * @param glyph the glyph to check
     * @param staff the closest staff
     * @param evals the classifier evaluations of the glyph
     * @return the evaluations, with the counted flags first if any
     */
    private Evaluation[] withCountedFlag (Glyph glyph,
                                          Staff staff,
                                          Evaluation[] evals)
    {
        if (!VectorSymbols.of(sheet).isEmpty() || isFlagged(glyph, evals)) {
            return evals;
        }

        // A glyph the classifier recognizes as something else is left to it
        if ((evals.length > 0) && (evals[0].grade >= constants.maxCountedFlagRivalGrade.getValue())) {
            return evals;
        }

        final Rectangle box = glyph.getBounds();
        final double interline = staff.getSpecificInterline();
        final double width = box.width / interline;
        final double height = box.height / interline;

        if ((width < constants.minCountedFlagWidth.getValue())
                || (width > constants.maxCountedFlagWidth.getValue())
                || (height > constants.maxCountedFlagHeight.getValue())) {
            return evals;
        }

        final int[] counts = strokeCounts(glyph);
        final int strokes = flagStrokes(counts);

        if ((strokes < 2) || (strokes > 3)
                || (height < (strokes * constants.minCountedFlagStrokeHeight.getValue()))) {
            return evals;
        }

        // Each stroke of a flag grows from the stem: a symbol touching a flag on its far side,
        // such as a fingering below a single flag, adds strokes away from the stem only
        final int atStem = strokesAtStem(counts);

        if (atStem < strokes) {
            logger.debug("{} has {} strokes but {} at its stem", glyph, strokes, atStem);

            return evals;
        }

        final StemInter stem = freeStemBefore(box, interline);

        if (stem == null) {
            return evals;
        }

        // The heads on the stem tell its direction: a short stem may run all along the flag
        final int dir = stem.computeDirection();

        if (dir == 0) {
            return evals;
        }

        final boolean up = dir < 0;

        // The spine of a clef has the loop of the clef on its other side, while a flag stem has
        // nothing there, except its head along a long flag: the half at the stem end is checked
        final double inkBefore = inkBefore(stem, box, up, interline);

        if (inkBefore > constants.maxCountedFlagInkBefore.getValue()) {
            logger.debug("{} has ink {} before its stem", glyph, inkBefore);

            return evals;
        }
        final Shape shape = (strokes == 2) ? (up ? Shape.FLAG_2 : Shape.FLAG_2_DOWN)
                : (up ? Shape.FLAG_3 : Shape.FLAG_3_DOWN);

        logger.debug("{} read as {} from {} strokes", glyph, shape, strokes);

        final Evaluation[] withFlag = new Evaluation[evals.length + 1];
        withFlag[0] = new Evaluation(shape, constants.countedFlagGrade.getValue());
        System.arraycopy(evals, 0, withFlag, 1, evals.length);

        return withFlag;
    }

    //-------------//
    // flagStrokes //
    //-------------//
    /**
     * Report how many strokes a vertical line crosses, through the middle half of a glyph,
     * as the most frequent count over its columns.
     *
     * @param counts the count of strokes in each column of the glyph
     * @return the most frequent count of strokes
     */
    private static int flagStrokes (int[] counts)
    {
        final int[] histo = new int[16];

        for (int x = counts.length / 4; x < ((3 * counts.length) / 4); x++) {
            histo[Math.min(counts[x], 15)]++;
        }

        int best = 0;

        for (int i = 1; i < histo.length; i++) {
            if (histo[i] > histo[best]) {
                best = i;
            }
        }

        return best;
    }

    //---------------//
    // strokesAtStem //
    //---------------//
    /**
     * Report how many strokes a vertical line crosses next to the stem, as the upper median
     * count over the quarter of glyph columns on the stem side (the left one, for a flag up or
     * down).
     *
     * @param counts the count of strokes in each column of the glyph
     * @return the median count of strokes at the stem
     */
    private static int strokesAtStem (int[] counts)
    {
        final int[] near = Arrays.copyOf(counts, Math.max(1, counts.length / 4));
        Arrays.sort(near);

        return near[near.length / 2];
    }

    //--------------//
    // strokeCounts //
    //--------------//
    /**
     * Count, in each column of a glyph, how many strokes a vertical line crosses.
     *
     * @param glyph the glyph to measure
     * @return the count of strokes, per column from the left
     */
    private int[] strokeCounts (Glyph glyph)
    {
        final Rectangle box = glyph.getBounds();
        final RunTable table = glyph.getRunTable();
        final int minGap = Math.max(2, (int) Math.rint(constants.minFlagStrokeGap.getValue()
                * sheet.getInterline()));
        final int[] counts = new int[box.width];

        for (int x = 0; x < box.width; x++) {
            int runs = 0;
            int gap = minGap;

            for (int y = 0; y < box.height; y++) {
                if (table.contains(new Point(x, y))) {
                    if (gap >= minGap) {
                        runs++;
                    }

                    gap = 0;
                } else {
                    gap++;
                }
            }

            counts[x] = runs;
        }

        return counts;
    }

    //-----------//
    // inkBefore //
    //-----------//
    /**
     * Report the ratio of ink, staff lines excluded, on the left of a stem along the half of a
     * glyph on its right which is at the stem end.
     *
     * @param stem      the stem
     * @param box       the glyph box
     * @param up        true for the top end, false for the bottom end
     * @param interline the staff interline
     * @return the ratio of inked pixels
     */
    private double inkBefore (StemInter stem,
                              Rectangle box,
                              boolean up,
                              double interline)
    {
        final ByteProcessor buf = sheet.getPicture().getSource(Picture.SourceKey.NO_STAFF);
        final Rectangle sb = stem.getBounds();
        final int x1 = sb.x - 2;
        final int x0 = Math.max(0, x1 - (int) Math.rint(constants.countedFlagInkWidth.getValue()
                * interline));
        final int yMid = box.y + (box.height / 2);
        final int y0 = Math.max(0, up ? box.y : yMid);
        final int y1 = Math.min(buf.getHeight(), up ? yMid : (box.y + box.height));
        int ink = 0;
        int total = 0;

        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                total++;

                if (buf.get(x, y) == 0) {
                    ink++;
                }
            }
        }

        return (total > 0) ? (double) ink / total : 0;
    }

    //-------------------//
    // hasOnlyBlackHeads //
    //-------------------//
    /**
     * Report whether a stem has heads, all black.
     *
     * @param stem the stem
     * @return true if so
     */
    private boolean hasOnlyBlackHeads (StemInter stem)
    {
        final SIGraph sig = system.getSig();
        int count = 0;

        for (Relation rel : sig.getRelations(stem, HeadStemRelation.class)) {
            if (sig.getOppositeInter(stem, rel).getShape() != Shape.NOTEHEAD_BLACK) {
                return false;
            }

            count++;
        }

        return count > 0;
    }

    //----------------//
    // freeStemBefore //
    //----------------//
    /**
     * Report the stem, if any, which ends along the left side of a box and which no beam
     * reaches.
     *
     * @param box       the glyph box
     * @param interline the staff interline
     * @return the stem found or null
     */
    private StemInter freeStemBefore (Rectangle box,
                                      double interline)
    {
        final SIGraph sig = system.getSig();
        final double maxDx = constants.maxCountedFlagStemDx.getValue() * interline;
        final double maxDy = constants.maxCountedFlagStemDy.getValue() * interline;

        for (Inter inter : sig.inters(StemInter.class)) {
            final StemInter stem = (StemInter) inter;
            final Rectangle sb = stem.getBounds();
            final double dx = box.x - (sb.x + sb.width);

            if ((dx < -sb.width) || (dx > maxDx)) {
                continue;
            }

            // The glyph lies along the top end or the bottom end of the stem
            final boolean atTop = Math.abs(box.y - sb.y) <= maxDy;
            final boolean atBottom = Math.abs((box.y + box.height) - (sb.y + sb.height)) <= maxDy;

            if (!atTop && !atBottom) {
                continue;
            }

            if (!sig.getRelations(stem, BeamStemRelation.class).isEmpty()) {
                continue;
            }

            // Only a black head takes a flag: a fingering may stand by the stem of a half note
            if (!hasOnlyBlackHeads(stem)) {
                continue;
            }

            return stem;
        }

        return null;
    }

    //------------//
    // isPoorFlag //
    //------------//
    /**
     * Whether, on a scan, the classifier best reads a glyph as a flag, but too poorly to keep it.
     *
     * @param evals the classifier evaluations of the glyph
     * @return true if so
     */
    private boolean isPoorFlag (Evaluation[] evals)
    {
        if ((evals.length == 0) || !VectorSymbols.of(sheet).isEmpty()) {
            return false;
        }

        final Shape shape = evals[0].shape;

        return (ShapeSet.FlagsUp.contains(shape) || ShapeSet.FlagsDown.contains(shape))
                && (evals[0].grade < constants.minFlagGrade.getValue());
    }

    //--------------//
    // splitTailDot //
    //--------------//
    /**
     * Split a flag glyph into the flag and a dot stuck at the end of its tail.
     * <p>
     * The tail of a flag thins out as it ends. A dot stuck there makes it end in a round blob,
     * at least twice as wide as the stroke that leads to it, of the size of a dot.
     *
     * @param glyph the flag glyph
     * @param shape the flag shape, which tells where its tail ends
     * @param staff the closest staff
     * @return the flag and dot glyphs, or null if no dot is stuck there
     */
    private Glyph[] splitTailDot (Glyph glyph,
                                  Shape shape,
                                  Staff staff)
    {
        final Rectangle box = glyph.getBounds();
        final double interline = staff.getSpecificInterline();
        final ByteProcessor buf = glyph.getBuffer();
        final int[] widths = new int[box.height];

        for (int y = 0; y < box.height; y++) {
            for (int x = 0; x < box.width; x++) {
                if (buf.get(x, y) == 0) {
                    widths[y]++;
                }
            }
        }

        // A flag up hangs down from its stem: its tail ends at the bottom
        final boolean tailAtBottom = ShapeSet.FlagsUp.contains(shape);
        final int end = tailAtBottom ? (box.height - 1) : 0;
        final int dir = tailAtBottom ? -1 : 1; // From tail end towards the flag
        final int span = (int) Math.ceil(constants.maxStuckDotHeight.getValue() * interline);

        if (box.height < (2 * span)) {
            return null;
        }

        // Widest row near the tail end
        int widest = end;

        for (int i = 0, y = end; i < span; i++, y += dir) {
            if (widths[y] > widths[widest]) {
                widest = y;
            }
        }

        final int dotWidth = widths[widest];

        if ((dotWidth < (constants.minStuckDotSize.getValue() * interline))
                || (dotWidth > (constants.maxStuckDotSize.getValue() * interline))) {
            return null;
        }

        // The neck: first row, towards the flag, at most half as wide as the dot
        int neck = widest;

        while ((neck >= 0) && (neck < box.height) && ((2 * widths[neck]) > dotWidth)) {
            neck += dir;
        }

        final int dotHeight = Math.abs(neck - end);

        if ((neck < 0) || (neck >= box.height)
                || (dotHeight < (constants.minStuckDotSize.getValue() * interline))
                || (dotHeight > (constants.maxStuckDotHeight.getValue() * interline))) {
            return null;
        }

        // The flag keeps the neck row, the dot the rows past it
        final int flagTop = tailAtBottom ? 0 : (neck);
        final int flagBot = tailAtBottom ? neck : (box.height - 1);
        final int dotTop = tailAtBottom ? (neck + 1) : 0;
        final int dotBot = tailAtBottom ? (box.height - 1) : (neck - 1);
        final Glyph flag = subGlyph(glyph, flagTop, flagBot);
        final Glyph dot = subGlyph(glyph, dotTop, dotBot);

        return ((flag != null) && (dot != null)) ? new Glyph[]{flag, dot} : null;
    }

    //----------//
    // subGlyph //
    //----------//
    /**
     * Build the glyph made of the provided rows of a glyph.
     *
     * @param glyph the glyph
     * @param top   the first row, relative to glyph top
     * @param bot   the last row, relative to glyph top
     * @return the glyph of these rows, trimmed to their ink, or null if empty
     */
    private static Glyph subGlyph (Glyph glyph,
                                   int top,
                                   int bot)
    {
        final Rectangle box = glyph.getBounds();
        final ByteProcessor buf = glyph.getBuffer();
        int left = box.width;
        int right = -1;

        for (int y = top; y <= bot; y++) {
            for (int x = 0; x < box.width; x++) {
                if (buf.get(x, y) == 0) {
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                }
            }
        }

        if (right < left) {
            return null;
        }

        buf.setRoi(left, top, right - left + 1, bot - top + 1);

        final ByteProcessor part = (ByteProcessor) buf.crop();
        final RunTable table = new RunTableFactory(Orientation.VERTICAL).createTable(part);

        return new Glyph(box.x + left, box.y + top, table);
    }

    //-----------//
    // isFlagged //
    //-----------//
    /**
     * Whether the classifier proposes a flag for a glyph with some confidence, or a flag is
     * already there.
     *
     * @param glyph the glyph to check
     * @param evals the classifier evaluations of the glyph
     * @return true if so
     */
    private boolean isFlagged (Glyph glyph,
                               Evaluation[] evals)
    {
        for (Evaluation eval : evals) {
            if ((ShapeSet.FlagsUp.contains(eval.shape) || ShapeSet.FlagsDown.contains(eval.shape))
                    && (eval.grade >= constants.minFlagGrade.getValue())) {
                return true;
            }
        }

        final Rectangle box = glyph.getBounds();

        for (Inter flag : system.getSig().inters(FlagInter.class)) {
            if (flag.getBounds().intersects(box)) {
                return true;
            }
        }

        return false;
    }

    //-----------------//
    // drawnClefChange //
    //-----------------//
    /**
     * Report the clef change that the PDF draws over a glyph within a staff, past its header,
     * if the classifier proposes no clef of this shape.
     *
     * @param glyph the glyph to check
     * @param staff the closest staff
     * @param evals the classifier evaluations of the glyph
     * @return the clef shape, or null
     */
    private Shape drawnClefChange (Glyph glyph,
                                   Staff staff,
                                   Evaluation[] evals)
    {
        if (glyph.getLeft() <= staff.getHeaderStop()) {
            return null;
        }

        final Shape shape = VectorChecker.drawnClefChange(glyph, system);

        if (shape == null) {
            return null;
        }

        for (Evaluation eval : evals) {
            if ((eval.shape == shape) || (eval.shape == Shape.G_CLEF && shape == Shape.G_CLEF_SMALL)
                    || (eval.shape == Shape.F_CLEF && shape == Shape.F_CLEF_SMALL)) {
                return null;
            }
        }

        return shape;
    }

    //---------------------//
    // isDoubleSharpShaped //
    //---------------------//
    /**
     * Report whether the provided glyph has the shape of a double sharp: about one interline
     * square, symmetric both ways, with full corners and center joined by thinner edges.
     * <p>
     * The classifier scores some engravings of the double sharp poorly, and below any use once
     * a staff line cuts it in two (scans of Beethoven's Moonlight Sonata, Chopin's
     * Fantaisie-Impromptu). Nothing else around notes has this shape: a head is round, so its
     * corners are empty, and a block fills its edges as much as its corners.
     *
     * @param glyph the glyph to check
     * @return true if so
     */
    private boolean isDoubleSharpShaped (Glyph glyph)
    {
        final Rectangle box = glyph.getBounds();
        final double interline = sheet.getInterline();
        final double minSide = constants.minDoubleSharpSide.getValue() * interline;
        final double maxSide = constants.maxDoubleSharpSide.getValue() * interline;

        if ((box.width < minSide) || (box.width > maxSide) || (box.height < minSide)
                || (box.height > maxSide)) {
            return false;
        }

        final RunTable table = glyph.getRunTable();
        final int w = box.width;
        final int h = box.height;
        final boolean[][] on = new boolean[h][w];

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                on[y][x] = table.contains(new Point(x, y));
            }
        }

        // Mirror symmetries
        int sameX = 0;
        int sameY = 0;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (on[y][x] == on[y][w - 1 - x]) {
                    sameX++;
                }

                if (on[y][x] == on[h - 1 - y][x]) {
                    sameY++;
                }
            }
        }

        final double area = w * h;
        final double minSymmetry = constants.minDoubleSharpSymmetry.getValue();

        if ((sameX / area < minSymmetry) || (sameY / area < minSymmetry)) {
            return false;
        }

        // Fill of each cell of a 3x3 grid
        final double[][] fill = new double[3][3];

        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                int count = 0;
                int total = 0;

                for (int y = (i * h) / 3; y < ((i + 1) * h) / 3; y++) {
                    for (int x = (j * w) / 3; x < ((j + 1) * w) / 3; x++) {
                        total++;

                        if (on[y][x]) {
                            count++;
                        }
                    }
                }

                fill[i][j] = (total > 0) ? (double) count / total : 0;
            }
        }

        final double corners = (fill[0][0] + fill[0][2] + fill[2][0] + fill[2][2]) / 4;
        final double edges = (fill[0][1] + fill[1][0] + fill[1][2] + fill[2][1]) / 4;

        return (glyph.getWeight() / area >= constants.minDoubleSharpFill.getValue())
                && (corners >= constants.minDoubleSharpCornerFill.getValue())
                && (fill[1][1] >= constants.minDoubleSharpCornerFill.getValue())
                && (edges <= constants.maxDoubleSharpEdgeFill.getValue());
    }

    //-----------------//
    // withDoubleSharp //
    //-----------------//
    /**
     * Put a double sharp evaluation first, at the grade given to a double sharp read from its
     * shape at least.
     *
     * @param evals the classifier evaluations
     * @return the evaluations, with a double sharp first
     */
    private Evaluation[] withDoubleSharp (Evaluation[] evals)
    {
        double grade = constants.doubleSharpShapeGrade.getValue();
        final List<Evaluation> kept = new ArrayList<>();

        for (Evaluation eval : evals) {
            if (eval.shape == Shape.DOUBLE_SHARP) {
                grade = Math.max(grade, eval.grade);
            } else {
                kept.add(eval);
            }
        }

        kept.add(0, new Evaluation(Shape.DOUBLE_SHARP, grade));

        return kept.toArray(Evaluation[]::new);
    }

    //---------------------//
    // hasScannedTrillSize //
    //---------------------//
    /**
     * Report whether, on a scan, the glyph has the dimensions of a trill sign and lies off its
     * staff.
     *
     * @param glyph the glyph to check
     * @param staff the closest staff
     * @return true if so
     */
    private boolean hasScannedTrillSize (Glyph glyph,
                                         Staff staff)
    {
        if (!VectorSymbols.of(sheet).isEmpty()) {
            return false;
        }

        final Rectangle box = glyph.getBounds();
        final double interline = staff.getSpecificInterline();
        final double width = box.width / interline;
        final double height = box.height / interline;

        if ((width < constants.minTrillWidth.getValue())
                || (width > constants.maxTrillWidth.getValue())
                || (height < constants.minTrillHeight.getValue())
                || (height > constants.maxTrillHeight.getValue())) {
            return false;
        }

        final double centerX = box.x + (box.width / 2.0);
        final double centerY = box.y + (box.height / 2.0);

        return (centerY < staff.getFirstLine().yAt(centerX))
                || (centerY > staff.getLastLine().yAt(centerX));
    }

    //------------------//
    // scannedRestShape //
    //------------------//
    /**
     * Report the rest shape, eighth or 32nd, whose dimensions and place a glyph has on a scan.
     * <p>
     * The classifier takes such a scanned rest for one, yet often grades it below 0.5, so it
     * does not survive as a rest. None of the 32nd rests of the scanned classics did (Bach's
     * Toccata in D minor, Tchaikovsky's Dumka), nor 61 of the 142 eighth rests of Beethoven's
     * Rondo a capriccio.
     *
     * @param glyph the glyph to check
     * @param staff the closest staff
     * @return ONE_32ND_REST, EIGHTH_REST, or null
     */
    private Shape scannedRestShape (Glyph glyph,
                                    Staff staff)
    {
        if (!VectorSymbols.of(sheet).isEmpty()) {
            return null;
        }

        final Rectangle box = glyph.getBounds();
        final double interline = staff.getSpecificInterline();
        final double width = box.width / interline;
        final double height = box.height / interline;
        final Shape shape;

        if ((width >= constants.min32ndRestWidth.getValue())
                && (width <= constants.max32ndRestWidth.getValue())
                && (height >= constants.min32ndRestHeight.getValue())
                && (height <= constants.max32ndRestHeight.getValue())) {
            shape = Shape.ONE_32ND_REST;
        } else if ((width >= constants.minEighthRestWidth.getValue())
                && (width <= constants.maxEighthRestWidth.getValue())
                && (height >= constants.minEighthRestHeight.getValue())
                && (height <= constants.maxEighthRestHeight.getValue())) {
            shape = Shape.EIGHTH_REST;
        } else {
            return null;
        }

        final double centerY = box.y + (box.height / 2.0);
        final double centerX = box.x + (box.width / 2.0);

        if ((centerY <= staff.getFirstLine().yAt(centerX))
                || (centerY >= staff.getLastLine().yAt(centerX))) {
            return null;
        }

        // A sharp or a flat has the dimensions of an eighth rest, but it is followed closely by
        // the head it alters (Chopin's Winter Wind étude, Beethoven's Rondo a capriccio)
        if (shape == Shape.EIGHTH_REST) {
            final double maxGap = constants.minRestHeadGap.getValue() * interline;

            for (Inter head : system.getSig().inters(HeadInter.class)) {
                final Rectangle hb = head.getBounds();
                final double headY = hb.y + (hb.height / 2.0);

                if ((hb.x >= centerX) && ((hb.x - (box.x + box.width)) < maxGap)
                        && (headY >= box.y) && (headY <= (box.y + box.height))) {
                    return null;
                }
            }
        }

        return shape;
    }

    //------------------//
    // isBassClefChange //
    //------------------//
    /**
     * Tell whether a glyph is the small bass clef of a clef change within a staff, on a scan.
     * <p>
     * The classifier reads most of them at about 0.7, but some only at 0.35 to 0.48, too low to
     * be kept, and may prefer a time digit 9 (Beethoven's Pathetique sonata, first movement, page
     * 2 on a scan). Such a glyph, with an F clef among its evaluations, is a clef change if it
     * has the dimensions of one and stands where it does: from the top line of the staff down to
     * a bit more than one interline above its bottom line. A time digit is shorter and ends on the
     * middle line.
     *
     * @param glyph the glyph to check
     * @param staff the closest staff
     * @param evals the classifier evaluations of the glyph
     * @return true if so
     */
    private boolean isBassClefChange (Glyph glyph,
                                      Staff staff,
                                      Evaluation[] evals)
    {
        if (!VectorSymbols.of(sheet).isEmpty() || (glyph.getLeft() <= staff.getHeaderStop())) {
            return false;
        }

        final Rectangle box = glyph.getBounds();
        final double interline = sheet.getInterline();
        final double width = box.width / interline;
        final double height = box.height / interline;

        if ((width < constants.minBassClefChangeWidth.getValue())
                || (width > constants.maxBassClefChangeWidth.getValue())
                || (height < constants.minBassClefChangeHeight.getValue())
                || (height > constants.maxBassClefChangeHeight.getValue())) {
            return false;
        }

        final double centerX = box.x + (box.width / 2.0);
        final double above = (staff.getFirstLine().yAt(centerX) - box.y) / interline;
        final double rise = (staff.getLastLine().yAt(centerX) - (box.y + box.height)) / interline;

        if ((Math.abs(above) > constants.maxBassClefChangeTopShift.getValue())
                || (rise < constants.minBassClefChangeRise.getValue())
                || (rise > constants.maxBassClefChangeRise.getValue())) {
            return false;
        }

        for (Evaluation eval : evals) {
            if (((eval.shape == Shape.F_CLEF) || (eval.shape == Shape.F_CLEF_SMALL))
                    && (eval.grade >= constants.minBassClefChangeEval.getValue())) {
                return true;
            }
        }

        return false;
    }

    //--------------------//
    // isTrebleClefChange //
    //--------------------//
    /**
     * Tell whether a glyph is the small treble clef of a clef change within a staff.
     * <p>
     * The classifier hardly knows this shape: it scores it too low to be kept, often below 0.1,
     * though G_CLEF is its first choice. Besides that choice, the glyph must have the dimensions
     * of such a clef and stand where it does, from a bit above the staff to a bit below it.
     *
     * @param glyph the glyph to check
     * @param staff the closest staff
     * @return true if so
     */
    private boolean isTrebleClefChange (Glyph glyph,
                                        Staff staff)
    {
        final Rectangle box = glyph.getBounds();
        final double interline = sheet.getInterline();
        final double width = box.width / interline;
        final double height = box.height / interline;

        if ((width < constants.minClefChangeWidth.getValue())
                || (width > constants.maxClefChangeWidth.getValue())
                || (height < constants.minClefChangeHeight.getValue())
                || (height > constants.maxClefChangeHeight.getValue())) {
            return false;
        }

        final double above = (staff.getFirstLine().yAt(box.x) - box.y) / interline;
        final double below = ((box.y + box.height) - staff.getLastLine().yAt(box.x)) / interline;

        if ((above < 0) || (above > constants.maxClefChangeMargin.getValue()) || (below < 0)
                || (below > constants.maxClefChangeMargin.getValue())) {
            return false;
        }

        final Evaluation[] top = classifier.evaluate(
                glyph,
                system,
                1,
                0.0,
                EnumSet.noneOf(Classifier.Condition.class));

        return (top.length > 0) && (top[0].shape == Shape.G_CLEF);
    }

    //----------//
    // topShape //
    //----------//
    /**
     * Report the best acceptable shape for a glyph.
     *
     * @param glyph the glyph to classify
     * @return the best shape, or null if none is acceptable
     */
    private Shape topShape (Glyph glyph)
    {
        final Evaluation[] top = classifier.evaluate(
                glyph,
                system,
                1,
                Grades.symbolMinGrade,
                EnumSet.of(Classifier.Condition.CHECKED));

        return (top.length > 0) ? top[0].shape : null;
    }

    //------------------//
    // getSymbolsGlyphs //
    //------------------//
    /**
     * Report the collection of glyphs as symbols candidates.
     * <p>
     * Using a too low weight threshold would result in explosion of symbols (and inter-symbol
     * relations), which would be a disaster in terms of resources. However, we need really fine
     * glyphs to detect small flags (slashed or not).
     * <p>
     * So, we define a list of "fine boxes" at system level, which represents the boxes of system
     * small head-chords. And we use a different threshold depending on whether a glyph candidate
     * intersects or not a fine box.
     *
     * @return the candidates (ordered by abscissa)
     */
    private List<Glyph> getSymbolsGlyphs (Map<SystemInfo, List<Glyph>> optionalsMap)
    {
        // Sorted by geometry (see below)
        List<Glyph> glyphs = new ArrayList<>();

        for (Glyph glyph : system.getGroupedGlyphs(GlyphGroup.SYMBOL)) {
            final int weight = glyph.getWeight();

            if (weight >= params.minWeight) {
                glyphs.add(glyph);
            } else if ((weight >= params.minFineWeight) && hitFineBox(glyph)) {
                glyphs.add(glyph);
            }
        }

        // Include optional glyphs as well
        List<Glyph> optionals = optionalsMap.get(system);

        if ((optionals != null) && !optionals.isEmpty()) {
            for (Glyph glyph : optionals) {
                final int weight = glyph.getWeight();

                if (weight >= params.minWeight) {
                    glyphs.add(glyph);
                } else if ((weight >= params.minFineWeight) && hitFineBox(glyph)) {
                    glyphs.add(glyph);
                }
            }
        }

        // Free glyphs come in registration order, which may vary from run to run
        Collections.sort(glyphs, Glyphs.byGeometry);

        return glyphs;
    }

    //------------//
    // hitFineBox //
    //------------//
    /**
     * Check whether the provided glyph intersects a fine box.
     *
     * @param glyph the glyph to check
     * @return true if in fine area
     */
    private boolean hitFineBox (Glyph glyph)
    {
        final Rectangle glyphBounds = glyph.getBounds();

        for (Rectangle box : fineBoxes) {
            if (box.intersects(glyphBounds)) {
                return true;
            }
        }

        return false;
    }

    //---------------//
    // trimStaffLine //
    //---------------//
    /**
     * Report the provided small glyph without the rows of a staff line it ends on, if any.
     *
     * @param glyph the glyph, no taller than an interline
     * @param staff the closest staff
     * @return the glyph without the staff line rows at its top or bottom, or null
     */
    private Glyph trimStaffLine (Glyph glyph,
                                 Staff staff)
    {
        final Rectangle box = glyph.getBounds();
        final int interline = staff.getSpecificInterline();

        if ((box.height > interline) || (box.width > interline)) {
            return null;
        }

        final Integer fore = sheet.getScale().getFore();
        final double halfLine = ((fore != null) ? fore : 3) / 2.0 + 0.5;
        final double xMid = box.getCenterX();

        for (LineInfo line : staff.getLines()) {
            final double y = line.yAt(xMid);
            final int bandTop = (int) Math.ceil(y - halfLine - 0.5);
            final int bandBot = (int) Math.floor(y + halfLine - 0.5);
            final int boxBot = box.y + box.height - 1;
            final int keepTop;
            final int keepBot;

            if ((bandTop > box.y) && (bandTop <= boxBot) && (bandBot >= boxBot)) {
                // Line at glyph bottom
                keepTop = box.y;
                keepBot = bandTop - 1;
            } else if ((bandBot < boxBot) && (bandBot >= box.y) && (bandTop <= box.y)) {
                // Line at glyph top
                keepTop = bandBot + 1;
                keepBot = boxBot;
            } else {
                continue;
            }

            final int height = keepBot - keepTop + 1;

            if (height < (box.height / 2)) {
                return null;
            }

            final ByteProcessor buf = glyph.getBuffer();
            buf.setRoi(0, keepTop - box.y, box.width, height);

            final ByteProcessor part = (ByteProcessor) buf.crop();
            final RunTable table = new RunTableFactory(Orientation.VERTICAL).createTable(part);
            final Glyph trimmed = new Glyph(box.x, keepTop, table);

            return (trimmed.getWeight() > 0) ? trimmed : null;
        }

        return null;
    }

    //-----------------//
    // processClusters //
    //-----------------//
    /**
     * Process all clusters of connected glyphs, based on the glyphs graph.
     *
     * @param systemGraph the graph of candidate glyphs, with their mutual distances
     */
    private void processClusters (SimpleGraph<Glyph, GlyphLink> systemGraph)
    {
        // Retrieve all the clusters of glyphs (sets of connected glyphs)
        final ConnectivityInspector<Glyph, GlyphLink> inspector = new ConnectivityInspector<>(
                systemGraph);
        final List<Set<Glyph>> sets = inspector.connectedSets();
        logger.debug("symbols sets: {}", sets.size());

        for (Set<Glyph> set : sets) {
            processSet(set, systemGraph);
        }
    }

    //------------//
    // processSet //
    //------------//
    /**
     * Process one set of connected glyphs.
     * <p>
     * A set too large is decomposed on its heaviest parts only, and each lighter part left is
     * read apart, as a dot only: the dots of a chord can be linked to a word written right above
     * them, whose letters would leave them out (Beethoven's sonata op.111 bar 8, under "sempre
     * pp"). Read as anything else, even as a staccato, these light parts give false symbols, and
     * right above or below a head they are pieces of it.
     *
     * @param set         the set of connected glyphs
     * @param systemGraph the graph of candidate glyphs, with their mutual distances
     */
    private void processSet (Set<Glyph> set,
                             SimpleGraph<Glyph, GlyphLink> systemGraph)
    {
        final int setSize = set.size();
        logger.debug("set size: {}", setSize);

        if (setSize == 1) {
            // The set is just an isolated glyph, to be evaluated directly
            final Glyph glyph = set.iterator().next();

            if (classifier.isBigEnough(glyph, sheet.getInterline())) {
                evaluateGlyph(glyph);
            }

            return;
        }

        final int maxPartCount = constants.maxPartCount.getValue();
        final Set<Glyph> subSet; // Use an upper limit for set size
        final Set<Glyph> rest = new LinkedHashSet<>();

        if (setSize <= maxPartCount) {
            subSet = set;
        } else {
            final List<Glyph> list = new ArrayList<>(set);
            Collections.sort(list, Glyphs.byReverseWeight);
            subSet = new LinkedHashSet<>(list.subList(0, maxPartCount));
            rest.addAll(list.subList(maxPartCount, list.size()));
            logger.debug("Symbol parts shrunk from {} to {}", setSize, maxPartCount);
        }

        // Use just the subgraph for this (sub)set
        final SimpleGraph<Glyph, GlyphLink> subGraph;
        subGraph = GlyphCluster.getSubGraph(subSet, systemGraph, true);
        new GlyphCluster(new SymbolAdapter(subGraph), GlyphGroup.SYMBOL).decompose();

        // A lighter part stuck to a heavy one may belong to it, as the dots of a bass clef do to
        // its body (Chopin's etude op.10 no.5, bar 83 on a scan): each heavy part is read once
        // more, together with the lighter parts stuck to it. Only clefs and flags are kept from
        // this, as a stray dot also makes a tuplet sign or a fermata of many a fragment (Debussy's
        // arabesque no.1, bar 51), and only when the heavy part alone reads otherwise
        for (Glyph heavy : subSet) {
            final List<Glyph> parts = new ArrayList<>();

            for (Glyph light : rest) {
                final GlyphLink link = systemGraph.getEdge(heavy, light);

                if ((link instanceof GlyphLink.Nearby)
                        && (((GlyphLink.Nearby) link).getDistance() <= params.maxStuckGap)) {
                    parts.add(light);
                }
            }

            if (!parts.isEmpty()) {
                parts.add(heavy);

                final Glyph compound = GlyphFactory.buildGlyph(parts);
                final Shape shape = topShape(compound);

                if ((shape != null)
                        && (ShapeSet.Clefs.contains(shape) || ShapeSet.Flags.contains(shape))
                        && (shape != topShape(heavy))) {
                    compound.addGroup(GlyphGroup.SYMBOL);
                    evaluateGlyph(compound);
                }
            }
        }

        // The lighter parts left are read one by one, as dots only
        for (Glyph glyph : rest) {
            if (classifier.isBigEnough(glyph, sheet.getInterline())) {
                evaluateGlyph(glyph, true);
            }
        }
    }

    //-------------------//
    // retrieveFineBoxes //
    //-------------------//
    /**
     * Define a fine box on the right side of every small chord, specifically meant for
     * detecting a potential small flag there.
     */
    private void retrieveFineBoxes ()
    {
        final List<Inter> smallChords = system.getSig().inters(SmallChordInter.class);

        for (Inter inter : smallChords) {
            final Rectangle box = inter.getBounds();
            final Rectangle fineBox = new Rectangle(
                    box.x + box.width,
                    box.y,
                    params.smallChordMargin,
                    box.height);
            fineBoxes.add(fineBox);
        }
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.Boolean printWatch = new Constant.Boolean(
                false,
                "Should we print out the stop watch?");

        private final Constant.Integer maxPartCount = new Constant.Integer(
                "Glyphs",
                7,
                "Maximum number of parts considered for a symbol");

        private final Constant.Ratio scannedTrillGrade = new Constant.Ratio(
                0.6,
                "Grade given to a trill of the expected dimensions on a scan");

        private final Constant.Ratio minScannedTrillGrade = new Constant.Ratio(
                0.05,
                "Minimum classifier grade for a scanned trill of the expected dimensions");

        private final Constant.Ratio minTrillWidth = new Constant.Ratio(
                1.9,
                "Minimum width of a scanned trill, in interlines");

        private final Constant.Ratio maxTrillWidth = new Constant.Ratio(
                3.2,
                "Maximum width of a scanned trill, in interlines");

        private final Constant.Ratio minTrillHeight = new Constant.Ratio(
                1.7,
                "Minimum height of a scanned trill, in interlines");

        private final Constant.Ratio maxTrillHeight = new Constant.Ratio(
                2.8,
                "Maximum height of a scanned trill, in interlines");

        private final Constant.Ratio scannedRestGrade = new Constant.Ratio(
                0.7,
                "Grade given to an eighth or 32nd rest of the expected dimensions on a scan");

        private final Constant.Ratio minRestHeadGap = new Constant.Ratio(
                0.6,
                "Minimum gap, in interlines, between a scanned eighth rest and a head after it");

        private final Constant.Ratio minEighthRestWidth = new Constant.Ratio(
                0.9,
                "Minimum width of an eighth rest, in interlines");

        private final Constant.Ratio maxEighthRestWidth = new Constant.Ratio(
                1.3,
                "Maximum width of an eighth rest, in interlines");

        private final Constant.Ratio minEighthRestHeight = new Constant.Ratio(
                1.7,
                "Minimum height of an eighth rest, in interlines");

        private final Constant.Ratio maxEighthRestHeight = new Constant.Ratio(
                2.3,
                "Maximum height of an eighth rest, in interlines");

        private final Constant.Ratio min32ndRestWidth = new Constant.Ratio(
                1.3,
                "Minimum width of a 32nd rest, in interlines");

        private final Constant.Ratio max32ndRestWidth = new Constant.Ratio(
                1.8,
                "Maximum width of a 32nd rest, in interlines");

        private final Constant.Ratio min32ndRestHeight = new Constant.Ratio(
                3.6,
                "Minimum height of a 32nd rest, in interlines");

        private final Constant.Ratio max32ndRestHeight = new Constant.Ratio(
                4.3,
                "Maximum height of a 32nd rest, in interlines");

        private final Scale.Fraction minClefChangeWidth = new Scale.Fraction(
                1.5,
                "Minimum width of a small treble clef");

        private final Scale.Fraction maxClefChangeWidth = new Scale.Fraction(
                2.4,
                "Maximum width of a small treble clef");

        private final Scale.Fraction minClefChangeHeight = new Scale.Fraction(
                4.8,
                "Minimum height of a small treble clef");

        private final Scale.Fraction maxClefChangeHeight = new Scale.Fraction(
                6.2,
                "Maximum height of a small treble clef");

        private final Scale.Fraction maxClefChangeMargin = new Scale.Fraction(
                1.5,
                "Maximum extent of a small treble clef above or below its staff");

        private final Constant.Ratio drawnTupletGrade = new Constant.Ratio(
                0.8,
                "Grade given to a tuplet number that the PDF draws");

        private final Constant.Ratio minTupletGrade = new Constant.Ratio(
                0.35,
                "Minimum grade for a tuplet sign not drawn by the PDF");

        private final Constant.Ratio drawnOrnamentGrade = new Constant.Ratio(
                0.8,
                "Grade given to an ornament that the PDF draws");

        private final Constant.Ratio drawnPedalGrade = new Constant.Ratio(
                0.8,
                "Grade given to a pedal mark that the PDF draws");

        private final Constant.Ratio drawnRestGrade = new Constant.Ratio(
                0.8,
                "Grade given to a rest that the PDF draws");

        private final Constant.Ratio drawnFermataGrade = new Constant.Ratio(
                0.8,
                "Grade given to a fermata that the PDF draws");

        private final Constant.Ratio drawnDynamicsGrade = new Constant.Ratio(
                0.8,
                "Grade given to a dynamic that the PDF draws");

        private final Constant.Ratio countedFlagGrade = new Constant.Ratio(
                0.6,
                "Grade given to a flag read from its strokes on a scan");

        private final Constant.Ratio maxCountedFlagRivalGrade = new Constant.Ratio(
                0.3,
                "Classifier grade of another shape from which a glyph is not read as a flag");

        private final Scale.Fraction minCountedFlagWidth = new Scale.Fraction(
                0.5,
                "Minimum width of a flag read from its strokes");

        private final Scale.Fraction maxCountedFlagWidth = new Scale.Fraction(
                1.4,
                "Maximum width of a flag read from its strokes");

        private final Scale.Fraction maxCountedFlagHeight = new Scale.Fraction(
                5.0,
                "Maximum height of a flag read from its strokes");

        private final Scale.Fraction minCountedFlagStrokeHeight = new Scale.Fraction(
                0.7,
                "Minimum height per stroke of a flag read from its strokes");

        private final Scale.Fraction minFlagStrokeGap = new Scale.Fraction(
                0.1,
                "Minimum white gap between two strokes of a flag");

        private final Scale.Fraction countedFlagInkWidth = new Scale.Fraction(
                0.6,
                "Width checked for ink on the left of the stem of a flag read from its strokes");

        private final Constant.Ratio maxCountedFlagInkBefore = new Constant.Ratio(
                0.15,
                "Maximum ratio of ink on the left of the stem of a flag read from its strokes");

        private final Scale.Fraction maxCountedFlagStemDx = new Scale.Fraction(
                0.3,
                "Maximum gap between a stem and a flag read from its strokes");

        private final Scale.Fraction maxCountedFlagStemDy = new Scale.Fraction(
                1.0,
                "Maximum vertical gap between the end of a stem and a flag read from its strokes");

        private final Constant.Ratio minFlagGrade = new Constant.Ratio(
                0.5,
                "Classifier grade from which a flag proposed for a glyph needs no help from the PDF");

        private final Constant.Ratio drawnFlagGrade = new Constant.Ratio(
                0.8,
                "Grade given to a flag that the PDF draws");

        private final Constant.Ratio drawnTimeGrade = new Constant.Ratio(
                0.9,
                "Grade given to a time signature that the PDF draws");

        private final Scale.Fraction minDoubleSharpSide = new Scale.Fraction(
                0.8,
                "Minimum width and height of a double sharp");

        private final Scale.Fraction maxDoubleSharpSide = new Scale.Fraction(
                1.4,
                "Maximum width and height of a double sharp");

        private final Constant.Ratio minDoubleSharpSymmetry = new Constant.Ratio(
                0.75,
                "Minimum ratio of pixels matching their mirror in a double sharp");

        private final Constant.Ratio minDoubleSharpFill = new Constant.Ratio(
                0.6,
                "Minimum ratio of black pixels in the box of a double sharp");

        private final Constant.Ratio minDoubleSharpCornerFill = new Constant.Ratio(
                0.8,
                "Minimum black ratio in the corners and the center of a double sharp");

        private final Constant.Ratio maxDoubleSharpEdgeFill = new Constant.Ratio(
                0.85,
                "Maximum black ratio between the corners of a double sharp");

        private final Constant.Ratio doubleSharpShapeGrade = new Constant.Ratio(
                0.75,
                "Grade given to a double sharp recognized from its shape");
        private final Constant.Ratio minAlterBeforeHeadGrade = new Constant.Ratio(
                0.1,
                "Minimum classifier grade of an accidental read right before a head");

        private final Constant.Ratio alterBeforeHeadGrade = new Constant.Ratio(
                0.5,
                "Grade given to an accidental read right before a head");

        private final Constant.Ratio minAlterHeadGrade = new Constant.Ratio(
                0.5,
                "Minimum grade of the head an accidental is read before");

        private final Scale.Fraction minAlterHeight = new Scale.Fraction(
                1.5,
                "Minimum height of an accidental read before a head");

        private final Scale.Fraction maxAlterHeight = new Scale.Fraction(
                3.6,
                "Maximum height of an accidental read before a head");

        private final Scale.Fraction maxAlterWidth = new Scale.Fraction(
                1.6,
                "Maximum width of an accidental read before a head");

        private final Scale.Fraction maxAlterHeadOverlap = new Scale.Fraction(
                0.3,
                "Maximum overlap between an accidental and the head it is read before");

        private final Scale.Fraction maxAlterHeadGap = new Scale.Fraction(
                1.0,
                "Maximum gap between an accidental and the head it is read before");

        private final Scale.Fraction maxAlterHeadDy = new Scale.Fraction(
                0.6,
                "Maximum vertical distance between an accidental and the head it is read before");
        private final Scale.Fraction minBassClefChangeWidth = new Scale.Fraction(
                1.7,
                "Minimum width of a small bass clef on a scan");

        private final Scale.Fraction maxBassClefChangeWidth = new Scale.Fraction(
                2.5,
                "Maximum width of a small bass clef on a scan");

        private final Scale.Fraction minBassClefChangeHeight = new Scale.Fraction(
                2.2,
                "Minimum height of a small bass clef on a scan");

        private final Scale.Fraction maxBassClefChangeHeight = new Scale.Fraction(
                3.0,
                "Maximum height of a small bass clef on a scan");

        private final Scale.Fraction maxBassClefChangeTopShift = new Scale.Fraction(
                0.4,
                "Maximum shift of the top of a small bass clef from the top line of its staff");

        private final Scale.Fraction minBassClefChangeRise = new Scale.Fraction(
                0.9,
                "Minimum gap from the bottom of a small bass clef up from the bottom line of its staff");

        private final Scale.Fraction maxBassClefChangeRise = new Scale.Fraction(
                1.8,
                "Maximum gap from the bottom of a small bass clef up from the bottom line of its staff");

        private final Constant.Ratio minBassClefChangeEval = new Constant.Ratio(
                0.25,
                "Minimum classifier grade of an F clef for a small bass clef change on a scan");

        private final Constant.Ratio clefChangeGrade = new Constant.Ratio(
                0.8,
                "Grade given to a small treble clef recognized from its shape");

        private final Constant.Integer maxEvaluationCount = new Constant.Integer(
                "Evaluations",
                2,
                "Maximum number of evaluations kept for a symbol");

        private final Scale.Fraction maxGap = new Scale.Fraction(
                0.8,
                "Maximum distance between two compound parts");

        private final Scale.Fraction maxStuckGap = new Scale.Fraction(
                0.15,
                "Maximum distance between a heavy part of a big set and a lighter part read with it");
        private final Scale.Fraction minStuckDotSize = new Scale.Fraction(
                0.3,
                "Minimum width and height of a dot stuck at the end of a flag tail");

        private final Scale.Fraction maxStuckDotSize = new Scale.Fraction(
                0.7,
                "Maximum width of a dot stuck at the end of a flag tail");

        private final Scale.Fraction maxStuckDotHeight = new Scale.Fraction(
                0.7,
                "Maximum height of a dot stuck at the end of a flag tail");

        private final Constant.Ratio maxLineDotGrade = new Constant.Ratio(
                0.5,
                "Maximum grade of a dot for a new try without the staff line it touches");

        private final Constant.Ratio minLightDotRatio = new Constant.Ratio(
                0.6,
                "Minimum ratio of smaller to larger side for a light part of a big set read as dot");

        private final Scale.AreaFraction minWeight = new Scale.AreaFraction(
                0.03,
                "Minimum weight for glyph consideration");

        private final Scale.AreaFraction minFineWeight = new Scale.AreaFraction(
                0.006,
                "Minimum weight for glyph consideration in a fine area");

        private final Scale.Fraction smallChordMargin = new Scale.Fraction(
                1,
                "Margin on right side of small chords to extend fine boxes");

        private final Constant.Ratio minSingleMarkRatio = new Constant.Ratio(
                0.75,
                "Minimum ratio of height to width for a P or F mark");

        private final Constant.Ratio minRestFilling = new Constant.Ratio(
                0.9,
                "Minimum ratio of ink in the box of a true whole or half rest");

        private final Scale.Fraction maxLetterAsP = new Scale.Fraction(
                1.75,
                "Maximum width for a P mark to be perhaps a letter");

        private final Scale.Fraction maxLettersAsPP = new Scale.Fraction(
                3.15,
                "Maximum width for a PP mark to be perhaps two letters");

        private final Scale.Fraction maxLettersAsMP = new Scale.Fraction(
                3.25,
                "Maximum width for a MP mark to be perhaps two letters");

        private final Scale.Fraction maxLetterGap = new Scale.Fraction(
                0.25,
                "Maximum abscissa gap between two letters of a word");

        private final Scale.Fraction minLetterHeight = new Scale.Fraction(
                0.45,
                "Minimum height of the next letter");

        private final Scale.Fraction maxLetterHeight = new Scale.Fraction(
                2.1,
                "Maximum height of the next letter");

        private final Scale.Fraction maxNextLetterWidth = new Scale.Fraction(
                2.2,
                "Maximum width of the next letter");

        private final Scale.Fraction letterMarginX = new Scale.Fraction(
                3.0,
                "Margin on left and right when looking for a letter");

        private final Scale.Fraction letterMarginY = new Scale.Fraction(
                2.0,
                "Margin above and below when looking for a letter");

        private final Scale.Fraction maxSymbolWidth = new Scale.Fraction(
                4.0,
                "Maximum width for a symbol");

        private final Scale.Fraction maxSymbolHeight = new Scale.Fraction(
                10.0,
                "Maximum height for a symbol (when found within staff abscissa range)");
    }

    //------------//
    // Parameters //
    //------------//
    /**
     * Class <code>Parameters</code> gathers all pre-scaled constants.
     */
    private static class Parameters
    {
        final double maxGap;

        final double maxStuckGap;

        final int maxSymbolWidth;

        final int maxSymbolHeight;

        final int smallChordMargin;

        final int minWeight;

        final int minFineWeight;

        Parameters (Scale scale)
        {
            maxGap = scale.toPixelsDouble(constants.maxGap);
            maxStuckGap = scale.toPixelsDouble(constants.maxStuckGap);
            maxSymbolWidth = scale.toPixels(constants.maxSymbolWidth);
            maxSymbolHeight = scale.toPixels(constants.maxSymbolHeight);
            smallChordMargin = scale.toPixels(constants.smallChordMargin);
            minWeight = scale.toPixels(constants.minWeight);
            minFineWeight = scale.toPixels(constants.minFineWeight);

            if (logger.isDebugEnabled()) {
                new Dumping().dump(this);
            }
        }
    }

    //---------------//
    // SymbolAdapter //
    //---------------//
    private class SymbolAdapter
            extends GlyphCluster.AbstractAdapter
    {
        private final Scale scale = sheet.getScale();

        SymbolAdapter (SimpleGraph<Glyph, GlyphLink> graph)
        {
            super(graph);
        }

        @Override
        public void evaluateGlyph (Glyph glyph,
                                   Set<Glyph> parts)
        {
            SymbolsBuilder.this.evaluateGlyph(glyph);
        }

        @Override
        public boolean isTooLarge (Rectangle symBox)
        {
            // Check width
            if (symBox.width > params.maxSymbolWidth) {
                return true;
            }

            // Check height (not limited if on left of system: braces / brackets)
            if (GeoUtil.center2D(symBox).getX() < system.getLeft()) {
                return false;
            } else {
                return symBox.height > params.maxSymbolHeight;
            }
        }

        @Override
        public boolean isTooLight (int weight)
        {
            double normed = scale.pixelsToAreaFrac(weight);

            return !classifier.isBigEnough(normed);
        }
    }
}
