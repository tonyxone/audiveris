//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                    S y m b o l s F i l t e r                                   //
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

import org.audiveris.omr.OMR;
import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Glyph;
import org.audiveris.omr.glyph.GlyphFactory;
import org.audiveris.omr.glyph.GlyphGroup;
import static org.audiveris.omr.glyph.GlyphGroup.SYMBOL;
import org.audiveris.omr.glyph.GlyphIndex;
import org.audiveris.omr.glyph.Grades;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.glyph.ShapeSet;
import org.audiveris.omr.image.ImageUtil;
import static org.audiveris.omr.image.PixelSource.BACKGROUND;
import static org.audiveris.omr.image.PixelSource.FOREGROUND;
import org.audiveris.omr.image.Template;
import org.audiveris.omr.run.Orientation;
import org.audiveris.omr.run.RunTable;
import org.audiveris.omr.run.RunTableFactory;
import org.audiveris.omr.sheet.PageCleaner;
import org.audiveris.omr.sheet.Picture;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.SystemManager;
import org.audiveris.omr.sheet.note.NoteHeadsBuilder;
import org.audiveris.omr.sheet.vector.VectorSymbols;
import org.audiveris.omr.sheet.ui.ImageView;
import org.audiveris.omr.sheet.ui.PixelBoard;
import org.audiveris.omr.sheet.ui.ScrollImageView;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AbstractBeamInter;
import org.audiveris.omr.sig.inter.BeamGroupInter;
import org.audiveris.omr.sig.inter.HeadChordInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.LedgerInter;
import org.audiveris.omr.sig.inter.LyricItemInter;
import org.audiveris.omr.sig.inter.SentenceInter;
import org.audiveris.omr.sig.inter.SlurInter;
import org.audiveris.omr.sig.inter.StemInter;
import org.audiveris.omr.sig.inter.WordInter;
import org.audiveris.omr.sig.relation.BeamPortion;
import org.audiveris.omr.sig.relation.BeamStemRelation;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.ui.BoardsPane;
import org.audiveris.omr.util.ByteUtil;
import org.audiveris.omr.util.HorizontalSide;
import static org.audiveris.omr.util.HorizontalSide.LEFT;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ij.process.ByteProcessor;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Area;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Class <code>SymbolsFilter</code> prepares a sheet image to allow the retrieval of symbols.
 * <ul>
 * <li>Staff lines are removed,
 * <li>All good inter instances are erased,
 * <li>All weak instances are also erased but kept apart as optional pixels (so that they can later
 * be considered by the symbols builder).
 * </ul>
 *
 * @author Hervé Bitteur
 */
public class SymbolsFilter
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(SymbolsFilter.class);

    /** Orientation chosen for symbol runs. */
    public static final Orientation SYMBOL_ORIENTATION = Orientation.VERTICAL;

    //~ Instance fields ----------------------------------------------------------------------------

    /** Related sheet. */
    private final Sheet sheet;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new SymbolsFilter object.
     *
     * @param sheet the related sheet
     */
    public SymbolsFilter (Sheet sheet)
    {
        this.sheet = sheet;
    }

    //~ Methods ------------------------------------------------------------------------------------

    //--------------------//
    // buildSymbolsGlyphs //
    //--------------------//
    /**
     * Build the symbols glyphs from the provided buffer.
     * <p>
     * Optional glyphs (corresponding to weak inters) are provided separately per system
     *
     * @param buffer image with symbols pixels
     */
    private void buildSymbolsGlyphs (ByteProcessor buffer)
    {
        // Runs
        final RunTableFactory runFactory = new RunTableFactory(SYMBOL_ORIENTATION);
        final RunTable runTable = runFactory.createTable(buffer);

        // Glyphs
        final List<Glyph> glyphs = GlyphFactory.buildGlyphs(runTable, new Point(0, 0), SYMBOL);
        logger.debug("Symbol glyphs: {}", glyphs.size());

        // Dispatch each glyph to its relevant system(s)
        dispatchPageSymbols(glyphs);
    }

    //---------------------//
    // dispatchPageSymbols //
    //---------------------//
    /**
     * Dispatch page symbols according to their containing system(s).
     *
     * @param glyphs the glyphs to dispatch
     */
    private void dispatchPageSymbols (List<Glyph> glyphs)
    {
        final GlyphIndex glyphIndex = sheet.getGlyphIndex();
        final List<SystemInfo> relevants = new ArrayList<>();
        final SystemManager systemManager = sheet.getSystemManager();

        for (Glyph glyph : glyphs) {
            final Glyph registeredGlyph = glyphIndex.registerOriginal(glyph);
            registeredGlyph.addGroup(GlyphGroup.SYMBOL);

            final Point center = registeredGlyph.getCentroid();
            systemManager.getSystemsOf(center, relevants);
            relevants.forEach(system -> system.addFreeGlyph(registeredGlyph));
        }
    }

    //---------//
    // process //
    //---------//
    /**
     * Start from the staff-free image, remove all good inters, and from the remaining
     * pixels build the symbols glyphs put in SYMBOL group.
     * <p>
     * For not good inters (some "weak" inters have already survived the first REDUCTION step)
     * we put them aside as optional glyphs that can take part of the symbols glyphs clustering and
     * thus compete for valuable compounds.
     * <p>
     * We also keep 1-letter words, since they might be symbols.
     *
     * @param optionalsMap (output) all weak glyphs gathered per system
     */
    public void process (Map<SystemInfo, List<Glyph>> optionalsMap)
    {
        logger.debug("SymbolsFilter running...");

        final ByteProcessor rawBuf = sheet.getPicture().getSource(Picture.SourceKey.NO_STAFF);
        final BufferedImage img = rawBuf.getBufferedImage();
        final ByteProcessor buffer = new ByteProcessor(img);

        // Prepare the ground for symbols retrieval, noting optional (weak) glyphs per system
        final Graphics2D g = img.createGraphics();
        final SymbolsCleaner eraser = new SymbolsCleaner(buffer, g, sheet);
        eraser.eraseInters(optionalsMap);
        buffer.threshold(127);

        // Keep a copy on disk?
        if (constants.saveSymbolsBuffer.isSet()) {
            ImageUtil.saveOnDisk(img, sheet.getId(), "symbols");
        }

        // Display for visual check?
        if (constants.displaySymbols.isSet() && (OMR.gui != null)) {
            sheet.getStub().getAssembly().addViewTab(
                    "Symbols",
                    new ScrollImageView(sheet, new SymbolsView(img, optionalsMap)),
                    new BoardsPane(new PixelBoard(sheet)));
        }

        buildSymbolsGlyphs(buffer);
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.Boolean displaySymbols = new Constant.Boolean(
                false,
                "Should we display the symbols image?");

        private final Constant.Boolean saveSymbolsBuffer = new Constant.Boolean(
                false,
                "Should we save symbols image on disk?");

        private final Scale.Fraction staffVerticalMargin = new Scale.Fraction(
                0.5,
                "Margin erased above & below staff header area");

        private final Constant.Integer maxSymbolLength = new Constant.Integer(
                "letter count",
                3,
                "Maximum number of chars for a word to be checked as a symbol");

        private final Scale.Fraction ledgerFringe = new Scale.Fraction(
                0.1,
                "Margin erased on each side of a ledger, for the fringe of a scanned one");

        private final Scale.Fraction minFringeLength = new Scale.Fraction(
                0.4,
                "Minimum length of a fringe run along a ledger to be erased");

        private final Scale.Fraction maxFringeThickness = new Scale.Fraction(
                0.1,
                "Maximum thickness of the ink left along a ledger to be erased as its fringe");

        private final Constant.Ratio minHeadContextualGrade = new Constant.Ratio(
                0.6,
                "Minimum contextual grade to hide a head");

        private final Constant.Ratio minSmallHeadGrade = new Constant.Ratio(
                0.6,
                "Minimum grade to hide a small head");

        private final Constant.Ratio minVoidHeadGrade = new Constant.Ratio(
                0.4,
                "Minimum own grade to hide a hollow head with a mere contextual grade");

        private final Constant.Ratio minPoorVoidHeadContextualGrade = new Constant.Ratio(
                0.7,
                "Minimum contextual grade to hide a hollow head of poor own grade");

        private final Constant.Ratio minPoorVoidHeadStemGrade = new Constant.Ratio(
                0.72,
                "Minimum stem grade to hide a hollow head of poor own grade");

        private final Constant.Ratio minPoorSmallHeadGrade = new Constant.Ratio(
                0.55,
                "Minimum own grade to hide a small head whose stems are all poor");
        private final Constant.Ratio maxRestStrokeGrade = new Constant.Ratio(
                0.5,
                "Maximum grade of a stem of small heads that may be a stroke of a rest");

        private final Scale.Fraction maxRestStrokeLength = new Scale.Fraction(
                2.0,
                "Maximum length of a stem of small heads that may be a stroke of a rest");

        private final Constant.Ratio minStemContextualGrade = new Constant.Ratio(
                0.7,
                "Minimum contextual grade to hide a stem");

        private final Scale.Fraction minBeamOverhang = new Scale.Fraction(
                0.5,
                "Minimum beam overhang past its end stem, to be left unerased");

        private final Scale.Fraction beamEndMargin = new Scale.Fraction(
                0.1,
                "Margin erased past the end stem of an overhanging beam");

        private final Scale.Fraction maxClefCurlWidth = new Scale.Fraction(
                2.0,
                "Maximum width of a slur that can be the lower curl of a treble clef change");

        private final Scale.Fraction minClefCurlHeight = new Scale.Fraction(
                0.7,
                "Minimum height of a slur that can be the lower curl of a treble clef change");

        private final Scale.Fraction maxClefCurlPieceWidth = new Scale.Fraction(
                1.2,
                "Maximum width of a slur that can be a piece of a treble clef change curl");

        private final Scale.Fraction minClefCurlPieceHeight = new Scale.Fraction(
                0.4,
                "Minimum height of a slur that can be a piece of a treble clef change curl");
    }

    //----------------//
    // SymbolsCleaner //
    //----------------//
    /**
     * Class <code>SymbolsCleaner</code> erases Inter instances to prepare symbols retrieval.
     * <ul>
     * <li>All the "strong" Inter instances are simply erased.</li>
     * <li>The "weak" ones are also erased but saved apart as optional glyphs.
     * Doing so, the {@link SymbolsBuilder} will be able to try all combinations with, as well as
     * without, these optional weak glyphs.</li>
     * </ul>
     * NOTA for text items: A one-char word within a one-word sentence is very suspicious and might
     * well be a symbol. Hence, we consider it as a "weak" inter whatever its assigned grade.
     * <p>
     * TODO: The saving of weak inters is implemented only for glyph-based inters and for notes.
     * Should it be extended to line-based inters (endings, wedges) and area-based inters (barlines,
     * brackets, beams)?
     */
    private static class SymbolsCleaner
            extends PageCleaner
    {
        /**
         * Current system list of weak glyphs.
         * Null value when processing strong inters, non-null value when processing weak ones.
         */
        private List<Glyph> systemWeaks;

        /** Bounds of the current system heads left in place, not to be trimmed by a ledger. */
        private final List<Rectangle> keptBoxes = new ArrayList<>();

        /**
         * Creates a new <code>SymbolsEraser</code> object.
         *
         * @param buffer page buffer
         * @param g      graphics context on buffer
         * @param sheet  related sheet
         */
        SymbolsCleaner (ByteProcessor buffer,
                        Graphics2D g,
                        Sheet sheet)
        {
            super(buffer, g, sheet);
        }

        //---------------//
        // erasableArea //
        //---------------//
        /**
         * Report the beam area to erase, which stops at the end stem on a side where the
         * beam has no stem of its own while a sibling beam ends at that stem.
         * <p>
         * Such a beam end runs over a symbol stuck to it (a clef, an accidental, an ornament).
         * Erased, it would leave a truncated symbol, never recognized.
         *
         * @param beam the beam to erase
         * @return the area to erase
         */
        private Area erasableArea (AbstractBeamInter beam)
        {
            final Area area = beam.getArea();
            final SIGraph sig = beam.getSig();
            final BeamGroupInter group = beam.getGroup();

            if ((area == null) || (sig == null) || (group == null)) {
                return area;
            }

            final Rectangle box = area.getBounds();
            int xMin = box.x;
            int xMax = box.x + box.width;

            for (HorizontalSide side : HorizontalSide.values()) {
                final Integer limit = sideLimit(beam, group, side, sig);

                if (limit != null) {
                    if (side == LEFT) {
                        xMin = Math.max(xMin, limit);
                    } else {
                        xMax = Math.min(xMax, limit);
                    }
                }
            }

            if ((xMin == box.x) && (xMax == box.x + box.width)) {
                return area;
            }

            if (xMax <= xMin) {
                return area;
            }

            final Area clipped = new Area(new Rectangle(xMin, box.y, xMax - xMin, box.height));
            clipped.intersect(area);
            logger.debug("{} erased only from x:{} to x:{}", beam, xMin, xMax);

            return clipped;
        }

        //-----------//
        // sideLimit //
        //-----------//
        /**
         * Report the abscissa past which a beam side is not erased.
         *
         * @param beam  the beam
         * @param group its beam group
         * @param side  the beam side
         * @param sig   the containing sig
         * @return the limit abscissa, or null if the whole side is to be erased
         */
        private Integer sideLimit (AbstractBeamInter beam,
                                   BeamGroupInter group,
                                   HorizontalSide side,
                                   SIGraph sig)
        {
            final BeamPortion portion = (side == LEFT) ? BeamPortion.LEFT : BeamPortion.RIGHT;
            StemInter outer = null; // Our outermost stem on that side

            for (Relation rel : sig.getRelations(beam, BeamStemRelation.class)) {
                if (((BeamStemRelation) rel).getBeamPortion() == portion) {
                    return null; // Beam has its own end stem
                }

                final StemInter stem = (StemInter) sig.getOppositeInter(beam, rel);

                if ((outer == null) || ((side == LEFT) ? (stem.getBounds().x < outer
                        .getBounds().x) : (stem.getBounds().x > outer.getBounds().x))) {
                    outer = stem;
                }
            }

            if (outer == null) {
                return null;
            }

            // A sibling beam ending at this same stem?
            boolean sibling = false;

            for (Inter member : group.getMembers()) {
                if (member != beam) {
                    final Relation rel = sig.getRelation(member, outer, BeamStemRelation.class);

                    if ((rel != null) && (((BeamStemRelation) rel).getBeamPortion() == portion)) {
                        sibling = true;
                        break;
                    }
                }
            }

            if (!sibling) {
                return null;
            }

            final Scale scale = sheet.getScale();
            final Rectangle stemBox = outer.getBounds();
            final int margin = scale.toPixels(constants.beamEndMargin);
            final int limit = (side == LEFT) ? stemBox.x - margin
                    : stemBox.x + stemBox.width + margin;
            final Rectangle beamBox = beam.getBounds();
            final int overhang = (side == LEFT) ? limit - beamBox.x
                    : beamBox.x + beamBox.width - limit;

            return (overhang >= scale.toPixelsDouble(constants.minBeamOverhang)) ? limit : null;
        }

        //-------//
        // visit //
        //-------//
        @Override
        public void visit (AbstractBeamInter beam)
        {
            processArea(erasableArea(beam));
        }

        //---------//
        // canHide //
        //---------//
        /**
         * Check if we can safely hide the inter (which cannot be mistaken for a symbol).
         * TODO: Quick hack, to be better implemented.
         *
         * @param inter the inter to check
         * @return true if we can safely hide the inter
         */
        @Override
        protected boolean canHide (Inter inter)
        {
            final double ctxGrade = inter.getBestGrade();

            if (inter instanceof StemInter) {
                return ctxGrade >= constants.minStemContextualGrade.getValue();
            }

            if (inter instanceof HeadInter) {
                return ctxGrade >= constants.minHeadContextualGrade.getValue();
            }

            return super.canHide(inter);
        }

        //-----------------------//
        // isBoostedStemLessHead //
        //-----------------------//
        /**
         * Report whether the inter is a stemless head whose own match, before
         * NoteHeadsBuilder's stem-less boost, is too weak to hide its pixels, or a chord
         * made only of such heads.
         *
         * @param inter the inter to check
         * @return true for such a head
         */
        private static boolean isBoostedStemLessHead (Inter inter)
        {
            // Heads are erased through their chord
            if (inter instanceof HeadChordInter chord) {
                final List<? extends Inter> notes = chord.getNotes();

                return !notes.isEmpty() && notes.stream().allMatch(
                        SymbolsCleaner::isBoostedStemLessHead);
            }

            if (!(inter instanceof HeadInter) || !ShapeSet.StemLessHeads.contains(inter.getShape())) {
                return false;
            }

            final double boost = NoteHeadsBuilder.getStemLessBoost();
            final double ratio = Grades.intrinsicRatio;
            final double grade = inter.getGrade();

            if ((boost <= 0) || (boost >= 1) || (grade >= ratio)) {
                return false;
            }

            final double unboosted = (grade - (boost * ratio)) / (1 - boost);

            return unboosted < constants.minHeadContextualGrade.getValue();
        }

        //------------//
        // isWeakHead //
        //------------//
        /**
         * Report whether the inter is a hollow or small head too weak to hide its pixels, or a chord
         * or stem holding only such heads.
         *
         * @param inter the inter to check
         * @return true for such a head, chord or stem
         */
        private static boolean isWeakHead (Inter inter)
        {
            if (inter instanceof HeadChordInter chord) {
                final List<? extends Inter> notes = chord.getNotes();

                return !notes.isEmpty() && notes.stream().allMatch(SymbolsCleaner::isWeakHead);
            }

            if (inter instanceof StemInter stem) {
                final Set<HeadInter> heads = stem.getHeads();

                return !heads.isEmpty() && heads.stream().allMatch(SymbolsCleaner::isWeakHead);
            }

            if (!(inter instanceof HeadInter)) {
                return false;
            }

            // A stem lifts the contextual grade of a small head, so its own grade tells here
            // (real cue and grace heads match at about .75 on a scan; the middle stroke of a
            // quarter rest or the curl of a clef change at .3 to .6)
            if ((inter.getShape() == Shape.NOTEHEAD_BLACK_SMALL)
                    || (inter.getShape() == Shape.NOTEHEAD_VOID_SMALL)) {
                if (inter.getGrade() < constants.minSmallHeadGrade.getValue()) {
                    return true;
                }

                if (inter.getGrade() >= constants.minPoorSmallHeadGrade.getValue()) {
                    return false;
                }

                // The top curl of a clef change may be read as a small head a bit better, on a
                // stem the clef line makes (Pathetique first movement, bar 181 on a scan): a
                // poor own grade then needs a stem that is a good one
                final Set<StemInter> stems = ((HeadInter) inter).getStems();

                return !stems.isEmpty() && stems.stream().allMatch(
                        stem -> stem.getGrade() < constants.minPoorVoidHeadStemGrade.getValue());
            }

            if (inter.getShape() != Shape.NOTEHEAD_VOID) {
                return false;
            }

            final double ctxGrade = inter.getBestGrade();

            if (ctxGrade < constants.minHeadContextualGrade.getValue()) {
                return true;
            }

            if (inter.getGrade() >= constants.minVoidHeadGrade.getValue()) {
                return false;
            }

            // A stem may lift a poor hollow match, often a piece of a clef change, above the
            // contextual limit (Mozart K. 545 bar 17 on a scan: small treble clef read as two
            // hollow heads on a stem the clef line makes). A poor own grade then needs a better
            // context, or a stem that is a good one. The stem the line of a clef makes may grade
            // up to .72 (Toccata in D minor, Pathetique sonata, Italian Concerto, on scans), while
            // the stem of a real poor hollow head grades .74 and up.
            if (ctxGrade < constants.minPoorVoidHeadContextualGrade.getValue()) {
                return true;
            }

            final Set<StemInter> stems = ((HeadInter) inter).getStems();

            return !stems.isEmpty() && stems.stream().allMatch(
                    stem -> stem.getGrade() < constants.minPoorVoidHeadStemGrade.getValue());
        }

        //--------------//
        // isRestStroke //
        //--------------//
        /**
         * Report whether, on a scan, the inter is a short and poor stem bearing only small heads
         * and no beam, or such a stem's small head or chord.
         * <p>
         * The strokes of a scanned quarter rest fit small heads on a stem: erasing them leaves no
         * rest to find (159 of the 335 quarter rests of Chopin's first Ballade on a scan). A grace
         * stem is longer and better.
         *
         * @param inter the inter to check
         * @return true for such a stem, head or chord
         */
        private boolean isRestStroke (Inter inter)
        {
            if (inter instanceof HeadChordInter chord) {
                final List<? extends Inter> notes = chord.getNotes();

                return !notes.isEmpty() && notes.stream().allMatch(this::isRestStroke);
            }

            if (inter instanceof HeadInter head) {
                final Set<StemInter> stems = head.getStems();

                return head.getShape().isSmallHead() && !stems.isEmpty()
                        && stems.stream().allMatch(this::isRestStroke);
            }

            if (!(inter instanceof StemInter stem)) {
                return false;
            }

            if ((stem.getGrade() >= constants.maxRestStrokeGrade.getValue())
                    || (stem.getBounds().height >= sheet.getScale().toPixels(
                            constants.maxRestStrokeLength))
                    || !stem.getBeams().isEmpty()) {
                return false;
            }

            final Set<HeadInter> heads = stem.getHeads();

            return !heads.isEmpty() && heads.stream().allMatch(h -> h.getShape().isSmallHead())
                    && VectorSymbols.of(sheet).isEmpty();
        }

        //------------//
        // isClefCurl //
        //------------//
        /**
         * Report whether the inter is a slur so short and so deep that it can be the lower curl
         * of a treble clef change, or a piece of it, which erasing would leave too broken to be
         * found.
         *
         * @param inter the inter to check
         * @return true for such a slur
         */
        private boolean isClefCurl (Inter inter)
        {
            if (!(inter instanceof SlurInter)) {
                return false;
            }

            final Scale scale = sheet.getScale();
            final Rectangle box = inter.getBounds();

            if ((box.width <= scale.toPixels(constants.maxClefCurlPieceWidth))
                    && (box.height >= scale.toPixels(constants.minClefCurlPieceHeight))) {
                return true;
            }

            return (box.width <= scale.toPixels(constants.maxClefCurlWidth))
                    && (box.height >= scale.toPixels(constants.minClefCurlHeight));
        }

        //-------------//
        // eraseInters //
        //-------------//
        /**
         * Erase from image graphics all instances of provided shapes.
         * <p>
         * We check text items for '3' or '6' characters, and consider these characters as
         * potential tuplet symbols when rather close from a chord.
         *
         * @param weaksMap (output) populated with the erased weak glyph instances per system
         */
        public void eraseInters (Map<SystemInfo, List<Glyph>> weaksMap)
        {
            final int maxSymbolLength = constants.maxSymbolLength.getValue();

            for (SystemInfo system : sheet.getSystems()) {
                final SIGraph sig = system.getSig();

                // Erase tablature areas
                eraseTablatures(system, constants.staffVerticalMargin);

                // Erase header area on each staff of the system
                eraseStavesHeader(system, constants.staffVerticalMargin);

                // Partition inters into strongs and weaks
                final List<Inter> strongs = new ArrayList<>();
                final List<Inter> weaks = new ArrayList<>();
                systemWeaks = null;
                keptBoxes.clear();

                for (Inter inter : sig.vertexSet()) {
                    if (inter.isRemoved()) {
                        continue;
                    }

                    if (inter.isFrozen()) {
                        strongs.add(inter);
                        continue;
                    }

                    // Save the lyrics
                    if (inter instanceof LyricItemInter item) {
                        strongs.add(item);
                        continue;
                    }

                    // Check short words
                    if (inter instanceof WordInter word) {
                        if (word.getValue().length() <= maxSymbolLength) {
                            continue;
                        }
                    }

                    // Members are handled via their ensemble
                    // Except for beams and words
                    if ((inter.getEnsemble() != null) //
                            && !(inter instanceof AbstractBeamInter)
                            && !(inter instanceof WordInter)) {
                        continue;
                    }

                    // Sentences are handled via their words
                    if (inter instanceof SentenceInter) {
                        continue;
                    }

                    // A stemless head kept only thanks to its stem-less boost is left in place.
                    // A whole-head template also fits the round top of an F clef: erasing those
                    // pixels, even as an optional glyph, splits the clef in two and it is never
                    // recognized. Left whole, the clef is, and SigReducer then prefers it.
                    if (isBoostedStemLessHead(inter)) {
                        keptBoxes.add(inter.getBounds());
                        continue;
                    }

                    // Likewise for a weak hollow or small head and its stem: the curl and line of
                    // a treble clef change fit them, and erasing them leaves no clef to find.
                    if (isWeakHead(inter) || isClefCurl(inter) || isRestStroke(inter)) {
                        keptBoxes.add(inter.getBounds());
                        continue;
                    }

                    if (canHide(inter)) {
                        strongs.add(inter);
                    } else {
                        weaks.add(inter);
                    }
                }

                // Simply erase the strongs
                strongs.forEach(inter -> inter.accept(this));

                // Save the weaks apart and erase them
                systemWeaks = new ArrayList<>();
                weaksMap.put(system, systemWeaks);
                weaks.forEach(inter -> inter.accept(this));

                systemWeaks = null;
            }
        }

        //-------------//
        // processArea //
        //-------------//
        @Override
        protected void processArea (Area area)
        {
            // Save the area corresponding glyph(s)?
            if (systemWeaks != null) {
                //                List<Glyph> glyphs = sheet.getGlyphIndex()
                //                        .retrieveGlyphs(
                //                                glyph.getMembers(),
                //                                GlyphLayer.SYMBOL,
                //                                true);
                //
                //                systemWeaks.addAll(glyphs);
            }

            // Erase the area
            super.processArea(area);
        }

        //--------------//
        // processGlyph //
        //--------------//
        @Override
        protected void processGlyph (Glyph glyph)
        {
            if (glyph == null) {
                return;
            }

            // Erase the glyph
            super.processGlyph(glyph);

            // Save the glyph?
            if (systemWeaks != null) {
                // The glyph may be made of several parts, so it's safer to restart from pixels
                List<Glyph> glyphs = GlyphFactory.buildGlyphs(
                        glyph.getRunTable(),
                        glyph.getTopLeft(),
                        GlyphGroup.SYMBOL);
                systemWeaks.addAll(glyphs);
            }
        }

        //------------//
        // savePixels //
        //------------//
        /**
         * Save the provided pixels as optional glyphs.
         *
         * @param box   the absolute bounding box of inter descriptor (perhaps larger than symbol)
         * @param fores foreground pixels with coordinates relative to descriptor bounding box
         */
        private void savePixels (Rectangle box,
                                 List<Point> fores)
        {
            final ByteProcessor buf = new ByteProcessor(box.width, box.height);
            ByteUtil.fill(buf, BACKGROUND);

            fores.forEach(p -> buf.set(p.x, p.y, FOREGROUND));

            // Runs
            final RunTableFactory factory = new RunTableFactory(SYMBOL_ORIENTATION);
            final RunTable runTable = factory.createTable(buf);

            // Glyphs
            final List<Glyph> glyphs = GlyphFactory.buildGlyphs(
                    runTable,
                    new Point(0, 0),
                    GlyphGroup.SYMBOL);

            systemWeaks.addAll(glyphs);
        }

        //-------//
        // visit //
        //-------//
        /**
         * Erase a ledger with its fringe.
         * <p>
         * The glyph of a scanned ledger misses the fuzzy rows along its edges. Left behind, they
         * hang as a hairline on the accidental just before the ledger and spoil its glyph, which
         * then matches no shape (Tchaikovsky's August on a scan, page 4). So, along a good ledger,
         * a band a bit thicker than the ledger is also cleared, column by column, wherever the ink
         * there does not go on past the band: a stroke crossing the ledger, as the stem of a
         * natural it runs into, keeps its pixels (Mozart's Fantasia in D minor on a scan, page 3),
         * and so does any ink there thicker than a fringe, as the bar of a sharp (Beethoven's
         * Tempest on a scan, page 4). Only runs along the ledger at least a bit long are cleared,
         * and a head left in place, as a whole head on the ledger, keeps its pixels (Rain, last bar).
         *
         * @param ledger the ledger to erase
         */
        @Override
        public void visit (LedgerInter ledger)
        {
            if (systemWeaks == null) {
                eraseLedgerRuns(ledger);
            }

            super.visit(ledger);

            if (systemWeaks != null) {
                return; // A weak ledger is kept apart as an optional glyph, as it is
            }

            final Line2D median = ledger.getMedian();

            if ((median == null) || (median.getX2() <= median.getX1())) {
                return;
            }

            final Scale scale = sheet.getScale();
            final double margin = scale.toPixelsDouble(constants.ledgerFringe);
            final int maxInk = scale.toPixels(constants.maxFringeThickness);
            final int minLength = scale.toPixels(constants.minFringeLength);
            final int half = (int) Math.ceil((ledger.getThickness() / 2) + margin);
            final double slope = (median.getY2() - median.getY1()) / (median.getX2() - median.getX1());
            final int xMin = Math.max(0, (int) Math.ceil(median.getX1()));
            final int xMax = Math.min(buffer.getWidth() - 1, (int) Math.floor(median.getX2()));
            final int width = xMax - xMin + 1;

            if (width <= 0) {
                return;
            }

            // Columns where the band may be cleared
            final int[] tops = new int[width];
            final boolean[] clear = new boolean[width];

            for (int x = xMin; x <= xMax; x++) {
                final int yc = (int) Math.rint(median.getY1() + (slope * (x - median.getX1())));
                final int top = yc - half;
                final int bottom = yc + half;
                tops[x - xMin] = top;

                if ((top < 1) || (bottom >= (buffer.getHeight() - 1))) {
                    continue;
                }

                if (isInk(x, top - 1) || isInk(x, bottom + 1)) {
                    continue; // Some stroke goes through the ledger here
                }

                if (isKept(x, top, bottom)) {
                    continue; // A head left in place, as a whole one on the ledger
                }

                int ink = 0;

                for (int y = top; y <= bottom; y++) {
                    if (isInk(x, y)) {
                        ink++;
                    }
                }

                if (ink > maxInk) {
                    continue; // Some symbol lies along the ledger here
                }

                clear[x - xMin] = true;
            }

            // A fringe runs along the ledger: a short run is rather the end of a curve that
            // touches it, as the bowl of a flat (Pathetique first movement, bar 250 on a scan)
            for (int dy = 0; dy <= (2 * half); dy++) {
                int start = -1;

                for (int i = 0; i <= width; i++) {
                    final boolean on = (i < width) && clear[i] && isInk(xMin + i, tops[i] + dy);

                    if (on) {
                        if (start < 0) {
                            start = i;
                        }
                    } else if (start >= 0) {
                        if ((i - start) >= minLength) {
                            for (int j = start; j < i; j++) {
                                buffer.set(xMin + j, tops[j] + dy, BACKGROUND);
                            }
                        }

                        start = -1;
                    }
                }
            }
        }

        //-----------------//
        // eraseLedgerRuns //
        //-----------------//
        /**
         * Erase the vertical runs of pixels that cross the glyph of a good ledger and are not
         * thicker than a line.
         * <p>
         * The glyph may hold only two of the five rows of a ledger. The band around it is then too
         * thin, and too few columns may be left between an accidental and the head on the ledger
         * (Chopin's Nocturne op. 9 no. 2, page 3, and Ballade no. 1, page 5, on scans).
         * A longer run belongs to another item that crosses the ledger, and is left alone.
         * So is the whole ledger of a head left in place, which might be split into small items
         * (the "Winter Wind" study, page 6).
         *
         * @param ledger the ledger to erase
         */
        private void eraseLedgerRuns (LedgerInter ledger)
        {
            final Glyph glyph = ledger.getGlyph();

            if (glyph == null) {
                return;
            }

            final Rectangle box = glyph.getBounds().intersection(
                    new Rectangle(0, 1, buffer.getWidth(), buffer.getHeight() - 2));

            if (keptBoxes.stream().anyMatch(kept -> kept.intersects(box))) {
                return;
            }

            final int maxFore = sheet.getScale().getMaxFore();

            for (int x = box.x; x < (box.x + box.width); x++) {
                int y = box.y;

                while ((y < (box.y + box.height)) && !isInk(x, y)) {
                    y++;
                }

                if (y >= (box.y + box.height)) {
                    continue;
                }

                int top = y;
                int bottom = y;

                while (((bottom - top) < maxFore) && (top > 0) && isInk(x, top - 1)) {
                    top--;
                }

                while (((bottom - top) < maxFore) && (bottom < (buffer.getHeight() - 1))
                        && isInk(x, bottom + 1)) {
                    bottom++;
                }

                if ((bottom - top + 1) <= maxFore) {
                    for (int i = top; i <= bottom; i++) {
                        buffer.set(x, i, BACKGROUND);
                    }
                }
            }
        }

        private boolean isKept (int x,
                                int top,
                                int bottom)
        {
            for (Rectangle box : keptBoxes) {
                if ((x >= box.x) && (x < (box.x + box.width)) && (bottom >= box.y)
                        && (top < (box.y + box.height))) {
                    return true;
                }
            }

            return false;
        }

        private boolean isInk (int x,
                               int y)
        {
            return buffer.get(x, y) < 128;
        }

        //-------//
        // visit //
        //-------//
        @Override
        public void visit (HeadInter head)
        {
            final Template tpl = head.getTemplate();
            final Rectangle tplBox = tpl.getBounds(head.getBounds());

            // Use underlying glyph (dilated only for strong inters)
            final List<Point> fores = tpl.getForegroundPixels(tplBox, buffer, systemWeaks == null);

            // Erase foreground pixels
            fores.forEach(p -> g.fillRect(tplBox.x + p.x, tplBox.y + p.y, 1, 1));

            // Save foreground pixels for optional (weak) glyphs
            if (systemWeaks != null) {
                savePixels(tplBox, fores);
            }
        }
    }

    //-------------//
    // SymbolsView //
    //-------------//
    /**
     * View dedicated to symbols.
     */
    private class SymbolsView
            extends ImageView
    {
        /** All optional glyphs. */
        private final Set<Glyph> optionals = new LinkedHashSet<>();

        SymbolsView (BufferedImage image,
                     Map<SystemInfo, List<Glyph>> optionalMap)
        {
            super(image);

            optionalMap.values().forEach(glyphs -> optionals.addAll(glyphs));
        }

        @Override
        protected void renderItems (Graphics2D g)
        {
            final Rectangle clip = g.getClipBounds();

            // Good inters are erased and not taken into account for symbols
            // Weak ones are temporarily erased and used as optional glyphs for symbols
            final Color oldColor = g.getColor();
            g.setColor(Color.GREEN);

            for (Glyph glyph : optionals) {
                final Rectangle box = glyph.getBounds();

                if (box.intersects(clip)) {
                    glyph.getRunTable().render(g, box.getLocation());
                }
            }

            g.setColor(oldColor);

            // Global sheet renderers
            sheet.renderItems(g);
        }
    }
}
