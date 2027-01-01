//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                    V e c t o r C h e c k e r                                   //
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

import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Glyph;
import org.audiveris.omr.glyph.Grades;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.image.Template;
import org.audiveris.omr.image.TemplateFactory;
import static org.audiveris.omr.run.Orientation.VERTICAL;
import org.audiveris.omr.run.RunTable;
import org.audiveris.omr.run.RunTableFactory;
import org.audiveris.omr.score.TimeRational;
import org.audiveris.omr.sheet.Picture;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.vector.VectorSymbols.Category;
import org.audiveris.omr.sheet.vector.VectorSymbols.Kind;
import org.audiveris.omr.sheet.vector.VectorSymbols.Symbol;
import org.audiveris.omr.sig.inter.AbstractBeamInter;
import org.audiveris.omr.sig.inter.AlterInter;
import org.audiveris.omr.sig.inter.ArticulationInter;
import org.audiveris.omr.sig.inter.AugmentationDotInter;
import org.audiveris.omr.sig.inter.ClefInter;
import org.audiveris.omr.sig.inter.FermataInter;
import org.audiveris.omr.sig.inter.FlagInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.KeyAlterInter;
import org.audiveris.omr.sig.inter.RestInter;
import org.audiveris.omr.sig.inter.SlurInter;
import org.audiveris.omr.sig.relation.Exclusion;
import org.audiveris.omr.sig.relation.NoExclusion;
import org.audiveris.omr.util.HorizontalSide;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ij.process.ByteProcessor;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Class <code>VectorChecker</code> checks the symbols recognized in a system against the
 * symbols a vector PDF page draws (see {@link VectorSymbols}).
 * <p>
 * A recognized symbol is confirmed when its center lies near the center of a drawn symbol of the
 * same kind (and, for a note head, of the same size), and its grade is raised accordingly.
 * Otherwise it is removed: the drawn symbol there is of another kind of the same category (a
 * hollow head on a black one, an augmentation dot on a staccato dot), or nothing of its category
 * is drawn there at all.
 * <p>
 * A category is checked in a system only where the PDF draws most of what was recognized: a page
 * may draw some symbols with a SMuFL font and others, such as its note heads, with an older one.
 * <p>
 * Note heads are checked as soon as they are built, before stems are looked for. The other
 * symbols are checked before they get linked to their notes.
 */
public abstract class VectorChecker
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(VectorChecker.class);

    //~ Constructors -------------------------------------------------------------------------------

    private VectorChecker ()
    {
    }

    //~ Static Methods -----------------------------------------------------------------------------

    //-------//
    // check //
    //-------//
    private static void check (SystemInfo system,
                               List<Inter> inters)
    {
        final VectorSymbols vectorSymbols = VectorSymbols.of(system.getSheet());

        if (vectorSymbols.isEmpty()) {
            return;
        }

        final Scale scale = system.getSheet().getScale();
        final double margin = scale.toPixelsDouble(constants.centerMargin);
        final boolean drawsSmallHeads = drawsSmallHeads(vectorSymbols, system.getSheet());

        // Verdict on each checked inter, per category
        final Map<Category, List<Inter>> confirmed = new EnumMap<>(Category.class);
        final Map<Category, List<Inter>> rejected = new EnumMap<>(Category.class);
        final Map<Category, List<Inter>> confused = new EnumMap<>(Category.class);

        for (Inter inter : inters) {
            if (inter.isRemoved()) {
                continue;
            }

            final Kind kind = kindOf(inter);

            if (kind == null) {
                continue;
            }

            final boolean same = isDrawn(vectorSymbols, inter, kind, margin);

            // A dot on a digit the PDF draws is a piece of a fingering: whatever the trust in
            // dots, it goes
            if (!same && (kind.category == Category.DOT) && isOnDigit(vectorSymbols, inter)) {
                if (inter.isVip()) {
                    logger.info("VIP {} is a piece of a digit", inter);
                }

                inter.remove();
                continue;
            }

            // So is a dot on an accidental the PDF draws, as the bit of a sharp's right stem left
            // out once small heads are read, which made a dotted note in Mozart's Rondo alla Turca,
            // or on a parenthesis, as the one of a cautionary head in Pachelbel's Canon (bar 61)
            if (!same && (kind.category == Category.DOT) && isOnAccidental(vectorSymbols, inter)) {
                if (inter.isVip()) {
                    logger.info("VIP {} is a piece of an accidental", inter);
                }

                inter.remove();
                continue;
            }

            // A small head the PDF does not draw, on a page that draws its small heads with a
            // known font, is a piece of another symbol: the hook of a quarter rest in the second
            // page of Hisaishi's Bygone Days, the slashed beams of a grace pair in the fourth one
            // of Sakamoto's Merry Christmas Mr. Lawrence. Heads as a whole are seldom trusted at
            // this step, their many weak candidates spoiling the agreement.
            if (!same && drawsSmallHeads && (inter instanceof HeadInter) && inter.getShape()
                    .isSmallHead()) {
                if (inter.isVip()) {
                    logger.info("VIP {} small head not drawn by the PDF", inter);
                }

                replaceByDrawnHead(system, vectorSymbols, (HeadInter) inter, kind, margin);
                inter.remove();
                continue;
            }

            // A staccato read where a full font draws no dot at all is not there either, whatever
            // the trust in dots, which augmentation dots read off their place may spoil
            if (!same && (kind == Kind.STACCATO) && vectorSymbols.isFullFont() && !isConfused(
                    vectorSymbols,
                    inter,
                    kind,
                    margin)) {
                if (inter.isVip()) {
                    logger.info("VIP {} not drawn by the PDF", inter);
                }

                inter.remove();
                continue;
            }

            final Map<Category, List<Inter>> verdict = same ? confirmed
                    : ((kind.category == Category.DOT)
                            && isConfused(vectorSymbols, inter, kind, margin)) ? confused
                                    : rejected;
            verdict.computeIfAbsent(kind.category, c -> new ArrayList<>()).add(inter);
        }

        // A category is trusted only where the PDF draws most of what was recognized: a page may
        // draw some symbols with a SMuFL font and others, such as its note heads, with another.
        // A dot read as a staccato, or the reverse, shows the PDF draws dots: it does not count
        // against trust, but is removed.
        int nConfirmed = 0;
        int nRemoved = 0;
        final List<Inter> drawn = new ArrayList<>();

        for (Category category : Category.values()) {
            final List<Inter> good = confirmed.getOrDefault(category, Collections.emptyList());
            final List<Inter> bad = new ArrayList<>(
                    rejected.getOrDefault(category, Collections.emptyList()));

            // A fermata is rare, and most read ones may be false: the font tells it is not there.
            // So does it for the articulations and clefs of a font whose symbols we read
            final boolean trusted = switch (category) {
                case FERMATA -> vectorSymbols.isKnownFont();
                case ARTICULATION -> vectorSymbols.isFullFont();
                // A clef read on the beamed small notes of a grace arpeggio, as in Mozart's
                // Rondo alla Turca, sets a wrong pitch for the rest of its staff, and a system
                // holds too few clefs for the agreement to tell
                case CLEF -> vectorSymbols.isFullFont();
                default -> good.size() >= constants.minAgreement.getValue() * (good.size() + bad
                        .size());
            };

            // A flag the PDF draws is confirmed, and kept from excluding the other drawn symbols
            // it touches, as the dot of a dotted eighth on a short stem in Bach's first prelude
            // of the Well-Tempered Clavier. One not drawn may be a small note's: it stays.
            if (category == Category.FLAG) {
                for (Inter inter : good) {
                    inter.setGrade(Math.max(inter.getGrade(), Grades.intrinsicRatio));
                }

                drawn.addAll(good);
                nConfirmed += good.size();

                continue;
            }

            // A rest drawn where it was read, of its very kind, is there, though a system with
            // few rests and one false reading does not trust the category: the two quarter rests
            // of page 2 of Debussy's first Arabesque, read weak, were purged
            if (!trusted && (category == Category.REST)) {
                confirm(good);
                drawn.addAll(good);
                nConfirmed += good.size();

                continue;
            }

            if (!trusted) {
                continue;
            }

            bad.addAll(confused.getOrDefault(category, Collections.emptyList()));
            confirm(good);
            drawn.addAll(good);

            for (Inter inter : bad) {
                if (inter.isVip()) {
                    logger.info("VIP {} not drawn by the PDF", inter);
                }

                inter.remove();
            }

            nConfirmed += good.size();
            nRemoved += bad.size();
        }

        keepDrawnOverlaps(drawn);
        keepDrawnRestsUnderSlursAndBeams(system, drawn);

        logger.debug("S#{} vector check: {} confirmed, {} removed", system.getId(), nConfirmed,
                nRemoved);
    }

    //---------//
    // confirm //
    //---------//
    /**
     * Raise the grade of recognized symbols the PDF draws.
     *
     * @param good the symbols drawn
     */
    private static void confirm (List<Inter> good)
    {
        for (Inter inter : good) {
            inter.setGrade(Math.max(inter.getGrade(), Grades.intrinsicRatio));

            // A rest chord got its grade from the rest as first read: as weak as it was,
            // the chord would be purged, and the drawn rest with it
            if ((inter instanceof RestInter rest) && (rest.getChord() != null)) {
                final Double chordGrade = rest.getChord().getGrade();
                rest.getChord().setGrade((chordGrade == null) ? Grades.intrinsicRatio
                        : Math.max(chordGrade, Grades.intrinsicRatio));
            }
        }
    }

    //-------------------//
    // keepDrawnOverlaps //
    //-------------------//
    /**
     * Two symbols of different kinds that the PDF both draws may overlap, such as the dot of a
     * rest under the next natural: neither excludes the other.
     *
     * @param drawn the recognized symbols the PDF draws
     */
    private static void keepDrawnOverlaps (List<Inter> drawn)
    {
        for (int i = 0; i < drawn.size(); i++) {
            final Inter inter = drawn.get(i);
            final var sig = inter.getSig();

            for (Inter other : drawn.subList(i + 1, drawn.size())) {
                if ((kindOf(other).category == kindOf(inter).category)
                        || !other.getBounds().intersects(inter.getBounds())) {
                    continue;
                }

                Exclusion exclusion;

                while ((exclusion = sig.getExclusion(inter, other)) != null) {
                    sig.removeEdge(exclusion);
                }

                if (!sig.containsEdge(inter, other) && !sig.containsEdge(other, inter)) {
                    sig.addEdge(inter, other, new NoExclusion());
                }
            }
        }
    }

    //----------------------------------//
    // keepDrawnRestsUnderSlursAndBeams //
    //----------------------------------//
    /**
     * A rest the PDF draws is not excluded by a slur or a beam that overlaps it.
     * <p>
     * A slur linked to notes gets a contextual grade a lone rest cannot match, so the rest
     * would lose. The slur may be a real one passing over the rest, or a false one read on
     * the hooks of rests close to flags, as in the bar of 16th rests of page 5 of Liszt's La
     * Campanella: either way, the notes after the rest would start early.
     * <p>
     * A beam linked to its stems wins the same way over a rest drawn right under it, as the
     * 16th rests between the beamed notes of the left hand in bar 200 of Liszt's second
     * Ballade: the notes of that voice then follow one another with no rest between.
     *
     * @param system the system to process
     * @param drawn  the recognized symbols the PDF draws
     */
    private static void keepDrawnRestsUnderSlursAndBeams (SystemInfo system,
                                                          List<Inter> drawn)
    {
        final var sig = system.getSig();
        final List<Inter> covers = sig.inters(new Class[] { SlurInter.class,
                AbstractBeamInter.class });

        for (Inter rest : drawn) {
            if (!(rest instanceof RestInter)) {
                continue;
            }

            final List<Inter> members = new ArrayList<>();
            members.add(rest);

            if (((RestInter) rest).getChord() != null) {
                members.add(((RestInter) rest).getChord());
            }

            for (Inter cover : covers) {
                if (cover.isRemoved() || !cover.getBounds().intersects(rest.getBounds())) {
                    continue;
                }

                for (Inter member : members) {
                    Exclusion exclusion;

                    while ((exclusion = sig.getExclusion(member, cover)) != null) {
                        sig.removeEdge(exclusion);
                    }

                    if (!sig.containsEdge(member, cover) && !sig.containsEdge(cover, member)) {
                        sig.addEdge(member, cover, new NoExclusion());
                    }
                }
            }
        }
    }

    //--------------//
    // isOnFingering //
    //--------------//
    /**
     * Tell whether the PDF draws a fingering digit at the center of a recognized symbol, and
     * no tuplet number: LilyPond writes its tuplet numbers in italics, and its fingerings
     * with digits of its own.
     *
     * @param inter the recognized symbol
     * @return false if the page is not read from a vector PDF or draws no fingering there
     */
    public static boolean isOnFingering (Inter inter)
    {
        final VectorSymbols vectorSymbols = VectorSymbols.of(inter.getSig().getSystem()
                .getSheet());

        if (vectorSymbols.isEmpty()) {
            return false;
        }

        final Point center = inter.getCenter();
        final Rectangle2D spot = new Rectangle2D.Double(center.x - 1, center.y - 1, 3, 3);

        if (!vectorSymbols.intersected(Category.TUPLET, inter.getBounds()).isEmpty()) {
            return false;
        }

        return isOnDigit(vectorSymbols, inter) && !vectorSymbols.intersected(Category.TIME, spot)
                .isEmpty();
    }

    //--------------------//
    // replaceByDrawnHead //
    //--------------------//
    /**
     * Put a head of standard size where the PDF draws one, at the place of a small head
     * candidate it does not draw, unless a standard head candidate is already there.
     * <p>
     * The templates of whole heads read a stack of them on ledgers as small ones (Liszt
     * Liebestraum page 5: three dotted whole notes of a chord above the staff were lost).
     *
     * @param system        the containing system
     * @param vectorSymbols the symbols the PDF draws
     * @param small         the small head candidate, about to be removed
     * @param kind          the kind of head
     * @param margin        margin around a symbol center
     */
    private static void replaceByDrawnHead (SystemInfo system,
                                            VectorSymbols vectorSymbols,
                                            HeadInter small,
                                            Kind kind,
                                            double margin)
    {
        final Shape shape = standardOf(small.getShape());
        final Staff staff = small.getStaff();

        if ((shape == null) || (staff == null)) {
            return;
        }

        final Point center = small.getCenter();
        final Rectangle2D spot = new Rectangle2D.Double(
                center.x - margin,
                center.y - margin,
                2 * margin,
                2 * margin);

        for (Symbol symbol : vectorSymbols.intersected(kind.category, spot)) {
            if ((symbol.kind() != kind) || symbol.small() || !isCentered(center, symbol, margin)) {
                continue;
            }

            final Rectangle box = symbol.bounds().getBounds();
            final Point2D drawn = new Point2D.Double(
                    symbol.bounds().getCenterX(),
                    symbol.bounds().getCenterY());

            // Is there a standard head there already?
            for (Inter other : system.getSig().inters(HeadInter.class)) {
                if (!other.isRemoved() && !other.getShape().isSmallHead() && (kindOf(other) == kind)
                        && isCentered(other.getCenter(), symbol, margin)) {
                    return;
                }
            }

            final double pitch = Math.rint(staff.pitchPositionOf(drawn));
            final HeadInter head = new HeadInter(box, shape, small.getGrade(), staff, pitch);

            // Like a head read by templates, it needs its glyph
            final Sheet sheet = system.getSheet();
            final Template template = TemplateFactory.getInstance().getCatalog(
                    sheet.getStub().getMusicFamily(),
                    staff.getHeadPointSize()).getTemplate(shape);

            if (head.retrieveGlyph(template, sheet.getPicture().getSource(Picture.SourceKey.BINARY))
                    == null) {
                return;
            }

            system.getSig().addVertex(head);

            if (small.isVip()) {
                logger.info("VIP {} replaced by drawn {}", small, head);
            }

            return;
        }
    }

    //------------//
    // standardOf //
    //------------//
    private static Shape standardOf (Shape smallShape)
    {
        return switch (smallShape) {
            case NOTEHEAD_BLACK_SMALL -> Shape.NOTEHEAD_BLACK;
            case NOTEHEAD_VOID_SMALL -> Shape.NOTEHEAD_VOID;
            case WHOLE_NOTE_SMALL -> Shape.WHOLE_NOTE;
            case BREVE_SMALL -> Shape.BREVE;
            default -> null;
        };
    }

    //-----------------//
    // drawsSmallHeads //
    //-----------------//
    /**
     * Tell whether the page draws small heads with a known font, as enough of them to read
     * small heads at all.
     */
    private static boolean drawsSmallHeads (VectorSymbols vectorSymbols,
                                            Sheet sheet)
    {
        if (!vectorSymbols.isKnownFont()) {
            return false;
        }

        final Rectangle2D page = new Rectangle2D.Double(0, 0, sheet.getWidth(), sheet.getHeight());

        return vectorSymbols.intersected(Category.HEAD, page).stream().filter(Symbol::small)
                .count() >= constants.minDrawnSmallHeads.getValue();
    }

    //----------------//
    // isOnAccidental //
    //----------------//
    /**
     * Tell whether the center of a recognized symbol lies within an accidental or a
     * parenthesis the PDF draws, and on no note head.
     */
    private static boolean isOnAccidental (VectorSymbols vectorSymbols,
                                           Inter inter)
    {
        final Point center = inter.getCenter();
        final Rectangle2D spot = new Rectangle2D.Double(center.x, center.y, 1, 1);

        if (!vectorSymbols.intersected(Category.HEAD, spot).isEmpty()) {
            return false;
        }

        for (Category category : new Category[] { Category.ACCIDENTAL, Category.PARENTHESIS }) {
            for (Symbol symbol : vectorSymbols.intersected(category, spot)) {
                if (symbol.bounds().contains(center.x, center.y)) {
                    return true;
                }
            }
        }

        return false;
    }

    //-------------------//
    // drawsNoAccidental //
    //-------------------//
    /**
     * Tell whether the page is read from a vector PDF which draws no accidental over a glyph.
     *
     * @param glyph the glyph
     * @param sheet the containing sheet
     * @return false if the page is not read from a vector PDF or draws an accidental there
     */
    public static boolean drawsNoAccidental (Glyph glyph,
                                             Sheet sheet)
    {
        final VectorSymbols vectorSymbols = VectorSymbols.of(sheet);

        return !vectorSymbols.isEmpty() && vectorSymbols.intersected(
                Category.ACCIDENTAL,
                glyph.getBounds()).isEmpty();
    }

    //-----------//
    // isOnDigit //
    //-----------//
    /**
     * Tell whether the center of a recognized symbol lies within a digit the PDF draws.
     */
    private static boolean isOnDigit (VectorSymbols vectorSymbols,
                                      Inter inter)
    {
        final Point center = inter.getCenter();
        final Rectangle2D spot = new Rectangle2D.Double(center.x, center.y, 1, 1);

        for (Symbol symbol : vectorSymbols.intersected(Category.TIME, spot)) {
            if (symbol.bounds().contains(center.x, center.y)) {
                return true;
            }
        }

        return false;
    }

    //-----------------//
    // drawnHeadBounds //
    //-----------------//
    /**
     * Report the bounds of the head that the PDF draws at the center of a recognized head.
     *
     * @param head the recognized head
     * @return the drawn bounds, or null if the PDF draws no such head there
     */
    public static Rectangle drawnHeadBounds (Inter head)
    {
        final Sheet sheet = head.getSig().getSystem().getSheet();
        final Kind kind = kindOf(head);

        if (kind == null) {
            return null;
        }

        final double margin = sheet.getScale().toPixelsDouble(constants.centerMargin);
        final Point center = head.getCenter();
        final Rectangle2D spot = new Rectangle2D.Double(
                center.x - margin,
                center.y - margin,
                2 * margin,
                2 * margin);

        for (Symbol symbol : VectorSymbols.of(sheet).intersected(kind.category, spot)) {
            if ((symbol.kind() == kind) && isCentered(center, symbol, margin)
                    && sizeFits(head, symbol)) {
                return symbol.bounds().getBounds();
            }
        }

        return null;
    }

    //---------//
    // isDrawn //
    //---------//
    /**
     * Tell whether the PDF draws, at the center of a recognized symbol, a symbol of the
     * same kind.
     *
     * @param inter the recognized symbol
     * @return false if the page is not read from a vector PDF or draws no such symbol there
     */
    public static boolean isDrawn (Inter inter)
    {
        return isDrawn(inter.getSig().getSystem().getSheet(), inter);
    }

    /**
     * Tell whether the PDF draws, at the center of a symbol not yet in the sig, a symbol of
     * the same kind.
     *
     * @param sheet the sheet at hand
     * @param inter the recognized symbol
     * @return false if the page is not read from a vector PDF or draws no such symbol there
     */
    public static boolean isDrawn (Sheet sheet,
                                   Inter inter)
    {
        final VectorSymbols vectorSymbols = VectorSymbols.of(sheet);
        final Kind kind = kindOf(inter);

        if (vectorSymbols.isEmpty() || (kind == null)) {
            return false;
        }

        final double margin = sheet.getScale().toPixelsDouble(constants.centerMargin);

        return isDrawn(vectorSymbols, inter, kind, margin);
    }

    private static boolean isDrawn (VectorSymbols vectorSymbols,
                                    Inter inter,
                                    Kind kind,
                                    double margin)
    {
        final Point center = inter.getCenter();
        final Rectangle2D spot = new Rectangle2D.Double(
                center.x - margin,
                center.y - margin,
                2 * margin,
                2 * margin);

        for (Symbol symbol : vectorSymbols.intersected(kind.category, spot)) {
            if ((symbol.kind() == kind) && isCentered(center, symbol, margin)
                    && sizeFits(inter, symbol)) {
                return true;
            }
        }

        return false;
    }

    //------------//
    // isConfused //
    //------------//
    /**
     * Tell whether the PDF draws, at the center of a recognized symbol, a symbol of the same
     * category but of another kind, such as a dot where a staccato was read.
     */
    private static boolean isConfused (VectorSymbols vectorSymbols,
                                       Inter inter,
                                       Kind kind,
                                       double margin)
    {
        final Point center = inter.getCenter();
        final Rectangle2D spot = new Rectangle2D.Double(
                center.x - margin,
                center.y - margin,
                2 * margin,
                2 * margin);

        for (Symbol symbol : vectorSymbols.intersected(kind.category, spot)) {
            if ((symbol.kind() != kind) && isCentered(center, symbol, margin)) {
                return true;
            }
        }

        return false;
    }

    //-----------------//
    // drawnClefChange //
    //-----------------//
    /**
     * Report the clef change the PDF draws over a glyph: a G or F clef whose bounds mostly
     * match those of the glyph.
     * <p>
     * The image of a small clef within a staff is hard to recognize: its tail may get lost with
     * the staff line, and the classifier take what remains for a time signature or a note.
     *
     * @param glyph  the glyph
     * @param system the containing system
     * @return G_CLEF_SMALL or F_CLEF_SMALL, or null if the PDF draws no such clef there
     */
    public static Shape drawnClefChange (Glyph glyph,
                                         SystemInfo system)
    {
        final VectorSymbols vectorSymbols = VectorSymbols.of(system.getSheet());

        if (vectorSymbols.isEmpty()) {
            return null;
        }

        final Rectangle box = glyph.getBounds();

        for (Symbol symbol : vectorSymbols.intersected(Category.CLEF, box)) {
            if (!overlapsMost(symbol.bounds(), box)) {
                continue;
            }

            switch (symbol.kind()) {
                case CLEF_G -> {
                    return Shape.G_CLEF_SMALL;
                }
                case CLEF_F -> {
                    return Shape.F_CLEF_SMALL;
                }
                default -> {}
            }
        }

        return null;
    }

    //-----------//
    // drawnFlag //
    //-----------//
    /**
     * Report the flag the PDF draws over a glyph: a flag of a regular note whose bounds mostly
     * match those of the glyph, with a glyph of the black pixels within the drawn flag.
     * <p>
     * The classifier may score a plain flag too low to keep it, as for the dotted eighths of
     * Bach's first prelude of the Well-Tempered Clavier, whose glyph also takes the dot in: the
     * flag is then made of its own pixels, so as not to overlap the dot.
     *
     * @param glyph  the glyph
     * @param system the containing system
     * @return the flag shape with its glyph, or null if the PDF draws no such flag there
     */
    public static Map.Entry<Shape, Glyph> drawnFlag (Glyph glyph,
                                                     SystemInfo system)
    {
        final Sheet sheet = system.getSheet();
        final VectorSymbols vectorSymbols = VectorSymbols.of(sheet);

        if (vectorSymbols.isEmpty()) {
            return null;
        }

        final Rectangle box = glyph.getBounds();
        final double minHeight = system.getSheet().getScale().toPixelsDouble(
                constants.minFlagHeight);

        // Flags of small notes are drawn smaller: they are left alone
        for (Symbol symbol : vectorSymbols.intersected(Category.FLAG, box)) {
            if ((symbol.bounds().getHeight() < minHeight) || !overlapsMost(symbol.bounds(), box)) {
                continue;
            }

            final Shape shape = flagShape(symbol.kind());

            final ByteProcessor binary = sheet.getPicture().getSource(Picture.SourceKey.BINARY);
            final Rectangle roi = symbol.bounds().getBounds().intersection(box);

            if ((shape == null) || roi.isEmpty()) {
                continue;
            }

            final Point offset = new Point();
            final RunTable table = new RunTableFactory(VERTICAL).createTable(binary, roi).trim(
                    offset);

            if (table.getWeight() == 0) {
                continue;
            }

            final Glyph flag = sheet.getGlyphIndex().registerOriginal(
                    new Glyph(roi.x + offset.x, roi.y + offset.y, table));

            return new AbstractMap.SimpleEntry<>(shape, flag);
        }

        return null;
    }

    //-------------//
    // graceHeads //
    //-------------//
    /**
     * Report the heads read in a staff where the PDF draws the small heads of a grace group:
     * one to four small notes, close together, right before a regular note, as the three
     * thirty-seconds of an arpeggio before the beat in Mozart's Rondo alla Turca.
     * <p>
     * A longer run of small notes is a cadenza, or cue notes to be played in time, as the oboe
     * cadenza of Beethoven's fifth symphony: they are left alone. So are small notes not
     * followed closely by a regular one.
     *
     * @param staff the staff to process
     * @param heads the heads read in the staff
     * @return the heads standing on such drawn grace heads
     */
    public static Set<Inter> graceHeads (Staff staff,
                                         List<Inter> heads)
    {
        final SystemInfo system = staff.getSystem();
        final VectorSymbols vectorSymbols = VectorSymbols.of(system.getSheet());
        final Set<Inter> graces = new LinkedHashSet<>();

        if (vectorSymbols.isEmpty() || heads.isEmpty()) {
            return graces;
        }

        final int interline = staff.getSpecificInterline();
        final Rectangle band = new Rectangle(
                staff.getAbscissa(HorizontalSide.LEFT),
                staff.getFirstLine().yAt(staff.getAbscissa(HorizontalSide.LEFT)) - (4 * interline),
                staff.getAbscissa(HorizontalSide.RIGHT) - staff.getAbscissa(HorizontalSide.LEFT),
                (8 + 4) * interline);
        final List<Symbol> drawn = new ArrayList<>(vectorSymbols.intersected(Category.HEAD, band));

        if (drawn.stream().noneMatch(Symbol::small)) {
            return graces;
        }

        drawn.sort(Comparator.comparingDouble(s -> s.bounds().getCenterX()));

        // Columns of drawn heads, as chords: small or regular
        final List<List<Symbol>> columns = new ArrayList<>();

        for (Symbol symbol : drawn) {
            final List<Symbol> last = columns.isEmpty() ? null : columns.get(columns.size() - 1);

            if ((last != null) && (last.get(0).small() == symbol.small()) && (Math.abs(symbol
                    .bounds().getCenterX() - last.get(0).bounds().getCenterX()) < (symbol
                            .bounds().getWidth() / 2))) {
                last.add(symbol);
            } else {
                final List<Symbol> column = new ArrayList<>();
                column.add(symbol);
                columns.add(column);
            }
        }

        final double maxGap = constants.maxGraceGap.getValue() * interline;
        final Set<Symbol> graceSymbols = new LinkedHashSet<>();

        for (int i = 0; i < columns.size(); i++) {
            if (!columns.get(i).get(0).small()) {
                continue;
            }

            // A run of small columns, each close to the next
            int j = i;

            while ((j + 1 < columns.size()) && columns.get(j + 1).get(0).small() && (gap(columns
                    .get(j), columns.get(j + 1)) <= maxGap)) {
                j++;
            }

            final boolean before = (i > 0) && columns.get(i - 1).get(0).small() && (gap(columns
                    .get(i - 1), columns.get(i)) <= maxGap);
            final boolean after = (j + 1 < columns.size()) && !columns.get(j + 1).get(0).small()
                    && (gap(columns.get(j), columns.get(j + 1)) <= maxGap);

            if (!before && after && ((j - i + 1) <= constants.maxGraceColumns.getValue())) {
                for (int k = i; k <= j; k++) {
                    graceSymbols.addAll(columns.get(k));
                }
            }

            i = j;
        }

        for (Inter head : heads) {
            final Point center = head.getCenter();

            for (Symbol symbol : graceSymbols) {
                if (isCentered(center, symbol, symbol.bounds().getWidth() / 2)) {
                    graces.add(head);
                    break;
                }
            }
        }

        return graces;
    }

    private static double gap (List<Symbol> left,
                               List<Symbol> right)
    {
        return right.get(0).bounds().getMinX() - left.get(0).bounds().getMaxX();
    }

    //------------//
    // drawnClefs //
    //------------//
    /**
     * Report the G and F clefs the PDF draws in a system, each as a glyph of the black pixels
     * within it, with the shape of a clef change.
     *
     * @param system the system to process
     * @return the glyphs of the drawn clefs, with their small shape
     */
    public static Map<Glyph, Shape> drawnClefs (SystemInfo system)
    {
        final Map<Glyph, Shape> clefs = new LinkedHashMap<>();

        for (Map.Entry<Glyph, Kind> entry : drawnGlyphs(system, Category.CLEF).entrySet()) {
            switch (entry.getValue()) {
                case CLEF_G -> clefs.put(entry.getKey(), Shape.G_CLEF_SMALL);
                case CLEF_F -> clefs.put(entry.getKey(), Shape.F_CLEF_SMALL);
                default -> {}
            }
        }

        return clefs;
    }

    //------------//
    // drawnFlags //
    //------------//
    /**
     * Report the flags of regular notes the PDF draws in a system, each as a glyph of the black
     * pixels within it, with its shape.
     *
     * @param system the system to process
     * @return the glyphs of the drawn flags, with their shape
     */
    public static Map<Glyph, Shape> drawnFlags (SystemInfo system)
    {
        final double minHeight = system.getSheet().getScale().toPixelsDouble(
                constants.minFlagHeight);
        final Map<Glyph, Shape> flags = new LinkedHashMap<>();

        // Flags of small notes are drawn smaller: they are left alone
        for (Map.Entry<Glyph, Kind> entry : drawnGlyphs(system, Category.FLAG).entrySet()) {
            final Glyph glyph = entry.getKey();
            final Shape shape = flagShape(entry.getValue());

            if ((shape != null) && (glyph.getHeight() >= minHeight)) {
                flags.put(glyph, shape);
            }
        }

        return flags;
    }

    //-----------//
    // flagShape //
    //-----------//
    private static Shape flagShape (Kind kind)
    {
        return switch (kind) {
            case FLAG_1_UP -> Shape.FLAG_1;
            case FLAG_1_DOWN -> Shape.FLAG_1_DOWN;
            case FLAG_2_UP -> Shape.FLAG_2;
            case FLAG_2_DOWN -> Shape.FLAG_2_DOWN;
            case FLAG_3_UP -> Shape.FLAG_3;
            case FLAG_3_DOWN -> Shape.FLAG_3_DOWN;
            case FLAG_4_UP -> Shape.FLAG_4;
            case FLAG_4_DOWN -> Shape.FLAG_4_DOWN;
            default -> null;
        };
    }

    //-----------//
    // drawnTime //
    //-----------//
    /**
     * Report the time signature the PDF draws over a glyph: digits of a time signature size,
     * a numerator above a denominator, whose bounds together mostly match those of the glyph.
     * <p>
     * The classifier may take one time signature for another of the same look, such as 6/4 for
     * 3/4 in the Emmentaler font of LilyPond.
     *
     * @param glyph  the glyph
     * @param system the containing system
     * @return the shape of a predefined time signature, or null
     */
    public static Shape drawnTime (Glyph glyph,
                                   SystemInfo system)
    {
        final TimeRational time = drawnTimeRational(glyph, system);

        return (time != null) ? timeShape(time) : null;
    }

    //-------------------//
    // drawnTimeRational //
    //-------------------//
    /**
     * Report the numerator and denominator of the time signature the PDF draws over a glyph,
     * whether a predefined time signature or not, such as the 3/2 of Brahms' Sapphic Ode.
     *
     * @param glyph  the glyph
     * @param system the containing system
     * @return the drawn time signature, or null
     */
    public static TimeRational drawnTimeRational (Glyph glyph,
                                                  SystemInfo system)
    {
        final VectorSymbols vectorSymbols = VectorSymbols.of(system.getSheet());

        if (vectorSymbols.isEmpty()) {
            return null;
        }

        final Rectangle box = glyph.getBounds();
        final double minHeight = system.getSheet().getScale().toPixelsDouble(
                constants.minTimeDigitHeight);
        final List<Symbol> digits = new ArrayList<>();
        Rectangle2D drawn = null;

        // Fingerings use the same digits, smaller
        for (Symbol symbol : vectorSymbols.intersected(Category.TIME, box)) {
            if (symbol.bounds().getHeight() >= minHeight) {
                digits.add(symbol);
                drawn = (drawn == null) ? (Rectangle2D) symbol.bounds().clone()
                        : drawn.createUnion(symbol.bounds());
            }
        }

        if ((drawn == null) || !overlapsMost(drawn, box)) {
            return null;
        }

        // Numerator digits above the middle, denominator digits below, each read left to right
        final double midY = drawn.getCenterY();
        digits.sort(Comparator.comparingDouble(d -> d.bounds().getX()));

        int num = 0;
        int den = 0;

        for (Symbol digit : digits) {
            if (digit.bounds().getCenterY() < midY) {
                num = (10 * num) + digit.kind().digit();
            } else {
                den = (10 * den) + digit.kind().digit();
            }
        }

        return ((num > 0) && (den > 0)) ? new TimeRational(num, den) : null;
    }

    //-----------//
    // timeShape //
    //-----------//
    /**
     * Report the predefined time signature shape of a time signature.
     *
     * @param time the time signature
     * @return its shape, or null if not predefined
     */
    public static Shape timeShape (TimeRational time)
    {
        return switch ((time.num * 100) + time.den) {
            case 404 -> Shape.TIME_FOUR_FOUR;
            case 202 -> Shape.TIME_TWO_TWO;
            case 204 -> Shape.TIME_TWO_FOUR;
            case 304 -> Shape.TIME_THREE_FOUR;
            case 504 -> Shape.TIME_FIVE_FOUR;
            case 604 -> Shape.TIME_SIX_FOUR;
            case 308 -> Shape.TIME_THREE_EIGHT;
            case 608 -> Shape.TIME_SIX_EIGHT;
            case 1208 -> Shape.TIME_TWELVE_EIGHT;
            default -> null;
        };
    }

    //--------------//
    // overlapsMost //
    //--------------//
    /**
     * Whether two boxes share most of their union.
     */
    private static boolean overlapsMost (Rectangle2D drawn,
                                         Rectangle2D box)
    {
        final Rectangle2D common = drawn.createIntersection(box);

        if (common.isEmpty()) {
            return false;
        }

        final double inter = common.getWidth() * common.getHeight();
        final double union = (drawn.getWidth() * drawn.getHeight())
                + (box.getWidth() * box.getHeight()) - inter;

        return inter >= (constants.minClefOverlap.getValue() * union);
    }

    //--------------//
    // drawnOctaves //
    //--------------//
    /**
     * Report the octave signs the PDF draws in a system: for each, a glyph of the black pixels
     * within the bounds of its value, with the kind of its value.
     *
     * @param system the system to process
     * @return the glyphs of the drawn octave values, with their kind
     */
    public static Map<Glyph, Kind> drawnOctaves (SystemInfo system)
    {
        return drawnGlyphs(system, Category.OCTAVE);
    }

    //-------------//
    // drawnGlyphs //
    //-------------//
    /**
     * Report the symbols of a category the PDF draws in a system: for each, a glyph of the
     * black pixels within its bounds, with its kind.
     *
     * @param system   the system to process
     * @param category the category of symbols
     * @return the glyphs of the drawn symbols, with their kind
     */
    private static Map<Glyph, Kind> drawnGlyphs (SystemInfo system,
                                                 Category category)
    {
        final Sheet sheet = system.getSheet();
        final VectorSymbols vectorSymbols = VectorSymbols.of(sheet);
        final Map<Glyph, Kind> glyphs = new LinkedHashMap<>();

        if (vectorSymbols.isEmpty()) {
            return glyphs;
        }

        final ByteProcessor binary = sheet.getPicture().getSource(Picture.SourceKey.BINARY);
        final Rectangle image = new Rectangle(0, 0, binary.getWidth(), binary.getHeight());

        for (Symbol symbol : vectorSymbols.intersected(category, system.getBounds())) {
            final Rectangle roi = symbol.bounds().getBounds().intersection(image);

            if (roi.isEmpty() || !system.getArea().contains(
                    symbol.bounds().getCenterX(),
                    symbol.bounds().getCenterY())) {
                continue;
            }

            final Point offset = new Point();
            final RunTable table = new RunTableFactory(VERTICAL).createTable(binary, roi).trim(
                    offset);

            if (table.getWeight() == 0) {
                continue;
            }

            glyphs.put(
                    sheet.getGlyphIndex().registerOriginal(
                            new Glyph(roi.x + offset.x, roi.y + offset.y, table)),
                    symbol.kind());
        }

        return glyphs;
    }

    //--------------//
    // drawnTuplets //
    //--------------//
    /**
     * Report the tuplet numbers the PDF draws in a system, as LilyPond does with lone italic
     * digits: for each, a glyph of the black pixels within the digit, with its kind.
     *
     * @param system the system to process
     * @return the glyphs of the drawn tuplet numbers, with their kind
     */
    public static Map<Glyph, Kind> drawnTuplets (SystemInfo system)
    {
        return drawnGlyphs(system, Category.TUPLET);
    }

    //------------------//
    // isUndrawnTuplet //
    //------------------//
    /**
     * Tell whether a tuplet sign was read far from any tuplet number a LilyPond page draws:
     * such a page writes them as lone italic digits, all read, and a sign read away from them
     * is a piece of a word or of another symbol. One read near a drawn number may stand for
     * it, a bit off its place.
     *
     * @param tuplet the tuplet sign read
     * @return true if so
     */
    public static boolean isUndrawnTuplet (Inter tuplet)
    {
        final Sheet sheet = tuplet.getSig().getSystem().getSheet();
        final VectorSymbols vectorSymbols = VectorSymbols.of(sheet);

        if (!vectorSymbols.isLilyPond()) {
            return false;
        }

        final Rectangle around = tuplet.getBounds();
        final int reach = sheet.getScale().toPixels(constants.maxTupletOffset);
        around.grow(reach, reach);

        return vectorSymbols.intersected(Category.TUPLET, around).isEmpty();
    }

    //-------------//
    // drawnPedals //
    //-------------//
    /**
     * Report the pedal marks the PDF draws in a system, each as a glyph of the black pixels
     * within it, with its kind.
     *
     * @param system the system to process
     * @return the glyphs of the drawn pedal marks, with their kind
     */
    public static Map<Glyph, Kind> drawnPedals (SystemInfo system)
    {
        return drawnGlyphs(system, Category.PEDAL);
    }

    //---------------//
    // drawnFermatas //
    //---------------//
    /**
     * Report the fermatas the PDF draws in a system, each as a glyph of the black pixels
     * within it.
     *
     * @param system the system to process
     * @return the glyphs of the drawn fermatas
     */
    public static List<Glyph> drawnFermatas (SystemInfo system)
    {
        return new ArrayList<>(drawnGlyphs(system, Category.FERMATA).keySet());
    }

    //----------------//
    // drawnOrnaments //
    //----------------//
    /**
     * Report the ornaments the PDF draws in a system: trills, mordents and turns, each as a
     * glyph of the black pixels within it, with its kind.
     *
     * @param system the system to process
     * @return the glyphs of the drawn ornaments, with their kind
     */
    public static Map<Glyph, Kind> drawnOrnaments (SystemInfo system)
    {
        return drawnGlyphs(system, Category.ORNAMENT);
    }

    //---------------//
    // drawnDynamics //
    //---------------//
    /**
     * Report the dynamics the PDF draws in a system, as LilyPond and SMuFL fonts draw them
     * letter by letter: for each, its letters and a glyph of the black pixels within it.
     *
     * @param system the system to process
     * @return the glyph of each drawn dynamic, with its letters, perhaps empty
     */
    public static Map<Glyph, String> drawnDynamics (SystemInfo system)
    {
        final Sheet sheet = system.getSheet();
        final VectorSymbols vectorSymbols = VectorSymbols.of(sheet);
        final Map<Glyph, String> glyphs = new LinkedHashMap<>();

        if (vectorSymbols.isEmpty()) {
            return glyphs;
        }

        final ByteProcessor binary = sheet.getPicture().getSource(Picture.SourceKey.BINARY);
        final Rectangle image = new Rectangle(0, 0, binary.getWidth(), binary.getHeight());

        for (Map.Entry<String, Rectangle2D> word : vectorSymbols.dynamicWords(system
                .getBounds())) {
            final Rectangle2D bounds = word.getValue();
            final Rectangle roi = bounds.getBounds().intersection(image);

            if (roi.isEmpty() || !system.getArea().contains(bounds.getCenterX(), bounds
                    .getCenterY())) {
                continue;
            }

            final Point offset = new Point();
            final RunTable table = new RunTableFactory(VERTICAL).createTable(binary, roi).trim(
                    offset);

            if (table.getWeight() > 0) {
                glyphs.put(
                        sheet.getGlyphIndex().registerOriginal(
                                new Glyph(roi.x + offset.x, roi.y + offset.y, table)),
                        word.getKey());
            }
        }

        return glyphs;
    }

    //---------------//
    // ornamentShape //
    //---------------//
    /**
     * Report the shape of a drawn ornament.
     * <p>
     * The export writes MORDENT as the inverted-mordent of MusicXML, a short trill with no
     * line, and MORDENT_INVERTED as its mordent, crossed by a line: a short trill, the prall
     * of LilyPond, is thus a MORDENT.
     *
     * @param kind the kind of drawn ornament
     * @return its shape
     */
    public static Shape ornamentShape (Kind kind)
    {
        return switch (kind) {
            case TRILL -> Shape.TR;
            case PRALL -> Shape.MORDENT;
            case MORDENT -> Shape.MORDENT_INVERTED;
            case TURN -> Shape.TURN;
            default -> Shape.TURN_INVERTED;
        };
    }

    //--------------//
    // missedGlyphs //
    //--------------//
    /**
     * Report a glyph for each symbol of a shape the PDF draws in a system where the image
     * analysis found no candidate: its black pixels within the drawn symbol bounds.
     * <p>
     * A dot drawn close to a note head, for instance, gets erased with the head before symbols
     * are looked for.
     *
     * @param system the system to process
     * @param shape  the shape of symbol
     * @param known  the bounds of candidates already found
     * @return the glyphs of the missed symbols
     */
    public static List<Glyph> missedGlyphs (SystemInfo system,
                                            Shape shape,
                                            Collection<Rectangle> known)
    {
        return missedGlyphs(system, shape, known, false);
    }

    /**
     * Report a glyph for each symbol of a shape the PDF draws in a system where the image
     * analysis found no candidate.
     * <p>
     * With byCenter, a drawn symbol is found only when a candidate covers its center: the
     * accidentals of a chord stand in columns where the long stems of a natural overlap the one
     * above or below it, and a natural read there must not hide the other one.
     *
     * @param system   the system to process
     * @param shape    the shape of symbol
     * @param known    the bounds of candidates already found
     * @param byCenter true to require a candidate on the center of the drawn symbol
     * @return the glyphs of the missed symbols
     */
    public static List<Glyph> missedGlyphs (SystemInfo system,
                                            Shape shape,
                                            Collection<Rectangle> known,
                                            boolean byCenter)
    {
        final Sheet sheet = system.getSheet();
        final VectorSymbols vectorSymbols = VectorSymbols.of(sheet);
        final Kind kind = kindOf(shape);
        final List<Glyph> glyphs = new ArrayList<>();

        if (vectorSymbols.isEmpty() || (kind == null)) {
            return glyphs;
        }

        final ByteProcessor binary = sheet.getPicture().getSource(Picture.SourceKey.BINARY);
        final Rectangle image = new Rectangle(0, 0, binary.getWidth(), binary.getHeight());

        for (Symbol symbol : vectorSymbols.intersected(kind.category, system.getBounds())) {
            if ((symbol.kind() != kind) || !system.getArea().contains(
                    symbol.bounds().getCenterX(),
                    symbol.bounds().getCenterY())) {
                continue;
            }

            final Rectangle roi = symbol.bounds().getBounds().intersection(image);

            if (roi.isEmpty() || known.stream().anyMatch(box -> byCenter ? box.contains(
                    roi.getCenterX(),
                    roi.getCenterY()) : box.intersects(roi))) {
                continue;
            }

            final Point offset = new Point();
            final RunTable table = new RunTableFactory(VERTICAL).createTable(binary, roi).trim(
                    offset);

            if (table.getWeight() == 0) {
                continue;
            }

            glyphs.add(sheet.getGlyphIndex().registerOriginal(
                    new Glyph(roi.x + offset.x, roi.y + offset.y, table)));
        }

        logger.debug("S#{} {} missed {}", system.getId(), glyphs.size(), shape);

        return glyphs;
    }

    //------------//
    // isCentered //
    //------------//
    /**
     * Whether a recognized symbol center lies near the center of the drawn symbol: closer
     * than a quarter of its size, or than the margin for a small symbol. A note head one step
     * off the drawn one overlaps it, but is half its height away.
     */
    private static boolean isCentered (Point center,
                                       Symbol symbol,
                                       double margin)
    {
        final Rectangle2D b = symbol.bounds();

        return (Math.abs(center.x - b.getCenterX()) <= Math.max(margin, b.getWidth() / 4))
                && (Math.abs(center.y - b.getCenterY()) <= Math.max(margin, b.getHeight() / 4));
    }

    //------------//
    // checkHeads //
    //------------//
    /**
     * Check the note heads of a system against the PDF.
     *
     * @param system the system to process
     */
    public static void checkHeads (SystemInfo system)
    {
        check(system, system.getSig().inters(HeadInter.class));

        // Only once checked: the ghosts left out, a page may agree enough with the PDF for its
        // heads to be trusted, and a font whose drawn heads lie off the read ones, as the one of
        // Bach's first Invention, would then remove the well read heads
        removeVoidGhosts(system);
        moveHeadsOntoDrawn(system);
        preferDrawnPitches(system);
        addMissedHeads(system);
    }

    //--------------------//
    // moveHeadsOntoDrawn //
    //--------------------//
    /**
     * On a page of a known font, move onto a drawn head the head read about a step off it,
     * when no head is read right on it.
     * <p>
     * A head with an accidental close on its left, high above the staff among ledgers, may
     * match its template only a few pixels lower than it is drawn, as the E flat after the E
     * natural in bar 163 of Chopin's first Ballade: its pitch then rounds to the step below,
     * a D flat, and the D that follows gets the flat as well.
     * <p>
     * Of the heads, of the drawn kind and size, that lie about a step above or below a drawn
     * head, the best one is moved. This is done only where most drawn heads are read right on,
     * so that a font whose heads lie off the read ones does not move the heads at all.
     *
     * @param system the system to process
     */
    private static void moveHeadsOntoDrawn (SystemInfo system)
    {
        final Sheet sheet = system.getSheet();
        final VectorSymbols vectorSymbols = VectorSymbols.of(sheet);

        if (vectorSymbols.isEmpty() || !vectorSymbols.isKnownFont()) {
            return;
        }

        final Scale scale = sheet.getScale();
        final double margin = scale.toPixelsDouble(constants.centerMargin);
        final double maxShift = scale.toPixelsDouble(constants.maxHeadShift);
        final List<Inter> heads = system.getSig().inters(HeadInter.class);

        // Drawn heads read right on, and the best head a step off each of the others
        int nDrawn = 0;
        int nRead = 0;
        final Map<Symbol, Inter> moves = new LinkedHashMap<>();

        for (Symbol symbol : vectorSymbols.intersected(Category.HEAD, system.getBounds())) {
            final Rectangle2D b = symbol.bounds();

            if (!system.getArea().contains(b.getCenterX(), b.getCenterY())) {
                continue;
            }

            nDrawn++;

            if (isReadOn(symbol, heads, margin)) {
                nRead++;

                continue;
            }

            final Rectangle2D spot = new Rectangle2D.Double(
                    b.getCenterX() - margin,
                    b.getCenterY() - maxShift,
                    2 * margin,
                    2 * maxShift);

            for (Inter head : heads) {
                if (head.isRemoved() || (kindOf(head) != symbol.kind()) || !sizeFits(head,
                        symbol) || !spot.contains(head.getCenter2D())) {
                    continue;
                }

                final Inter other = moves.get(symbol);

                if ((other == null) || (head.getGrade() > other.getGrade())) {
                    moves.put(symbol, head);
                }
            }
        }

        if ((nDrawn == 0) || (nRead < (constants.minAgreement.getValue() * nDrawn))) {
            return;
        }

        final Set<Inter> moved = new LinkedHashSet<>();

        for (Map.Entry<Symbol, Inter> entry : moves.entrySet()) {
            final Inter head = entry.getValue();

            if (!moved.add(head) || isDrawn(vectorSymbols, head, kindOf(head), margin)) {
                continue; // Already moved, or right on another drawn head
            }

            final Rectangle2D b = entry.getKey().bounds();
            final Rectangle box = head.getBounds();
            box.translate(
                    (int) Math.rint(b.getCenterX() - box.getCenterX()),
                    (int) Math.rint(b.getCenterY() - box.getCenterY()));

            if (head.isVip()) {
                logger.info("VIP {} moved onto drawn head at {}", head, box);
            }

            logger.debug("{} moved onto drawn head at {}", head, box);
            head.setBounds(box);
        }
    }

    //----------------//
    // addMissedHeads //
    //----------------//
    /**
     * On a page of a known font, read the heads that are drawn and that no head of their
     * kind and size was read on.
     * <p>
     * The whole notes of a tremolo have ledgers so close to its strokes that these ledgers are
     * not found, nor the heads on them (Sakamoto's Merry Christmas Mr. Lawrence, page 5).
     * <p>
     * A head off its staff must come with its ledgers, otherwise it belongs to a text, such as
     * a tempo mark. This is done only where most drawn heads are read right on.
     *
     * A hollow head hidden by its neighbor in a second, or by its stem and ledger, may be read there
     * with a grade too low to be kept (Chopin's sonata op. 35, page 4): the best head read
     * on a drawn one gets a minimum grade.
     *
     * @param system the system to process
     */
    private static void addMissedHeads (SystemInfo system)
    {
        final Sheet sheet = system.getSheet();
        final VectorSymbols vectorSymbols = VectorSymbols.of(sheet);

        if (vectorSymbols.isEmpty() || !vectorSymbols.isKnownFont()) {
            return;
        }

        final double margin = sheet.getScale().toPixelsDouble(constants.centerMargin);
        final List<Inter> heads = system.getSig().inters(HeadInter.class);
        final List<Symbol> missed = new ArrayList<>();
        final List<Inter> weaks = new ArrayList<>();
        final boolean drawsSmallHeads = drawsSmallHeads(vectorSymbols, sheet);
        int nDrawn = 0;

        for (Symbol symbol : vectorSymbols.intersected(Category.HEAD, system.getBounds())) {
            final Rectangle2D b = symbol.bounds();

            if ((symbol.small() && !drawsSmallHeads) || !system.getArea().contains(
                    b.getCenterX(),
                    b.getCenterY())) {
                continue;
            }

            nDrawn++;

            if (!isReadOn(symbol, heads, margin)) {
                missed.add(symbol);
            } else if (!symbol.small()) {
                final Inter best = bestOn(symbol, heads, margin);

                if ((best != null) && (best.getGrade() < constants.minDrawnHeadGrade.getValue())) {
                    weaks.add(best);
                }
            }
        }

        if ((nDrawn - missed.size()) < (constants.minAgreement.getValue() * nDrawn)) {
            return;
        }

        for (Inter weak : weaks) {
            weak.setGrade(constants.minDrawnHeadGrade.getValue());
        }

        final ByteProcessor buffer = sheet.getPicture().getSource(Picture.SourceKey.BINARY);

        for (Symbol symbol : missed) {
            final Shape shape = headShape(symbol);
            final Staff staff = staffOf(symbol, system, buffer);

            if ((shape == null) || (staff == null)) {
                continue;
            }

            final Rectangle2D b = symbol.bounds();
            final double pitch = Math.rint(
                    staff.pitchPositionOf(new Point2D.Double(b.getCenterX(), b.getCenterY())));
            final HeadInter head = new HeadInter(
                    b.getBounds(),
                    shape,
                    constants.drawnHeadGrade.getValue(),
                    staff,
                    pitch);
            final Template template = TemplateFactory.getInstance().getCatalog(
                    sheet.getStub().getMusicFamily(),
                    staff.getHeadPointSize()).getTemplate(shape);

            if (head.retrieveGlyph(template, buffer) != null) {
                system.getSig().addVertex(head);
                logger.debug("{} read from its drawn head", head);
            }
        }
    }

    //--------//
    // bestOn //
    //--------//
    /**
     * Report the best head read on a drawn head, with its kind and size.
     *
     * @param symbol the drawn head
     * @param heads  the heads read
     * @param margin maximum distance between centers
     * @return the best head, or null if none
     */
    private static Inter bestOn (Symbol symbol,
                                 List<Inter> heads,
                                 double margin)
    {
        Inter best = null;

        for (Inter head : heads) {
            if (!head.isRemoved() && ((best == null) || (head.getGrade() > best.getGrade()))
                    && isReadOn(symbol, List.of(head), margin)) {
                best = head;
            }
        }

        return best;
    }

    //-----------//
    // headShape //
    //-----------//
    private static Shape headShape (Symbol symbol)
    {
        final boolean small = symbol.small();

        return switch (symbol.kind()) {
            case HEAD_BLACK -> small ? Shape.NOTEHEAD_BLACK_SMALL : Shape.NOTEHEAD_BLACK;
            case HEAD_VOID -> small ? Shape.NOTEHEAD_VOID_SMALL : Shape.NOTEHEAD_VOID;
            case HEAD_WHOLE -> small ? Shape.WHOLE_NOTE_SMALL : Shape.WHOLE_NOTE;
            case HEAD_BREVE -> small ? Shape.BREVE_SMALL : Shape.BREVE;
            default -> null;
        };
    }

    //---------//
    // staffOf //
    //---------//
    /**
     * Report the closest staff of a drawn head, for which every ledger needed is there.
     *
     * @param symbol the drawn head
     * @param system the containing system
     * @param buffer the binary image
     * @return the staff, or null if none
     */
    private static Staff staffOf (Symbol symbol,
                                  SystemInfo system,
                                  ByteProcessor buffer)
    {
        final Rectangle2D b = symbol.bounds();
        final Point2D center = new Point2D.Double(b.getCenterX(), b.getCenterY());
        final List<Staff> staves = new ArrayList<>(system.getStaves());
        staves.sort(Comparator.comparingDouble(st -> Math.abs(st.pitchPositionOf(center))));

        for (Staff staff : staves) {
            if (staff.isTablature() || (staff.getLineCount() != 5)) {
                continue;
            }

            final int pitch = (int) Math.rint(staff.pitchPositionOf(center));
            final int dir = (pitch < 0) ? -1 : 1;
            boolean ok = true;

            for (int p = 6; ok && (p <= Math.abs(pitch)); p += 2) {
                ok = hasLedger(b, staff, dir * p, buffer);
            }

            if (ok) {
                return staff;
            }
        }

        return null;
    }

    //-----------//
    // hasLedger //
    //-----------//
    /**
     * Tell whether a ledger sticks out of a head, on either side of it.
     */
    private static boolean hasLedger (Rectangle2D head,
                                      Staff staff,
                                      int pitch,
                                      ByteProcessor buffer)
    {
        final Scale scale = staff.getSystem().getSheet().getScale();
        final double dx = scale.toPixelsDouble(constants.ledgerSideMargin);
        final int dy = scale.toPixels(constants.centerMargin);

        for (double x : new double[] { head.getMinX() - dx, head.getMaxX() + dx }) {
            final int col = (int) Math.rint(x);
            final int row = (int) Math.rint(staff.pitchToOrdinate(x, pitch));

            for (int y = Math.max(0, row - dy); y <= (row + dy); y++) {
                if ((col >= 0) && (col < buffer.getWidth()) && (y < buffer.getHeight())
                        && (buffer.get(col, y) == 0)) {
                    return true;
                }
            }
        }

        return false;
    }

    //----------//
    // isReadOn //
    //----------//
    /**
     * Tell whether a head of the drawn kind and size is read right on a drawn head.
     *
     * @param symbol the drawn head
     * @param heads  the heads read in the system
     * @param margin margin around the drawn center
     * @return true if so
     */
    private static boolean isReadOn (Symbol symbol,
                                     List<Inter> heads,
                                     double margin)
    {
        for (Inter head : heads) {
            if (!head.isRemoved() && (kindOf(head) == symbol.kind()) && sizeFits(head, symbol)
                    && isCentered(head.getCenter(), symbol, margin)) {
                return true;
            }
        }

        return false;
    }

    //--------------------//
    // preferDrawnPitches //
    //--------------------//
    /**
     * On a page of a known font, let the head read right on a drawn head beat the stronger
     * heads that overlap it and that the page does not draw.
     * <p>
     * A void head drawn on a ledger, with another ledger just above, may match its template
     * better between the two ledgers than on its own, as the chords of the third page of
     * Beethoven's fifth symphony: the stronger head is then a step too high, while a weaker
     * one lies right on the drawn head.
     * <p>
     * Of the heads centered on a drawn head, of its kind and size, only the best centered one
     * is kept from its undrawn competitors, which it takes the grade of.
     * <p>
     * An undrawn head of the other size goes as well, even weaker: once a page reads small
     * heads, a small black head fits well inside a drawn standard one, gets a stem of its own
     * and breaks the chord, as the third of the fourth page of Sakamoto's Merry Christmas Mr.
     * Lawrence.
     *
     * @param system the system to process
     */
    private static void preferDrawnPitches (SystemInfo system)
    {
        final Sheet sheet = system.getSheet();
        final VectorSymbols vectorSymbols = VectorSymbols.of(sheet);

        if (vectorSymbols.isEmpty() || !vectorSymbols.isKnownFont()) {
            return;
        }

        final double margin = sheet.getScale().toPixelsDouble(constants.centerMargin);
        final List<Inter> heads = system.getSig().inters(HeadInter.class);

        // The best centered head on each drawn head
        final Map<Symbol, Inter> best = new LinkedHashMap<>();

        for (Inter head : heads) {
            final Kind kind = kindOf(head);

            if (head.isRemoved() || (kind == null)) {
                continue;
            }

            final Point center = head.getCenter();
            final Rectangle2D spot = new Rectangle2D.Double(
                    center.x - margin,
                    center.y - margin,
                    2 * margin,
                    2 * margin);

            for (Symbol symbol : vectorSymbols.intersected(kind.category, spot)) {
                if ((symbol.kind() == kind) && isCentered(center, symbol, margin) && sizeFits(
                        head,
                        symbol)) {
                    final Inter other = best.get(symbol);

                    if ((other == null) || (offset(head, symbol) < offset(other, symbol))) {
                        best.put(symbol, head);
                    }
                }
            }
        }

        for (Inter head : new LinkedHashSet<>(best.values())) {
            if (head.isRemoved()) {
                continue;
            }

            final boolean small = head.getShape().isSmallHead();

            for (Inter other : heads) {
                if ((other == head) || other.isRemoved()
                        || !other.getBounds().intersects(head.getBounds())) {
                    continue;
                }

                // A weaker head is left to the competition, unless not of the drawn size
                final boolean stronger = other.getGrade() > head.getGrade();

                if (!stronger && (other.getShape().isSmallHead() == small)) {
                    continue;
                }

                final Kind otherKind = kindOf(other);

                if ((otherKind == null) || isDrawn(vectorSymbols, other, otherKind, margin)) {
                    continue;
                }

                if (head.isVip() || other.isVip()) {
                    logger.info("VIP {} drawn, beats {}", head, other);
                }

                if (stronger) {
                    head.setGrade(other.getGrade());
                }

                other.remove();
            }
        }
    }

    /**
     * Report how far the center of a recognized symbol lies from the center of a drawn one.
     */
    private static double offset (Inter inter,
                                  Symbol symbol)
    {
        final Point center = inter.getCenter();

        return Math.hypot(
                center.x - symbol.bounds().getCenterX(),
                center.y - symbol.bounds().getCenterY());
    }

    //------------------//
    // removeVoidGhosts //
    //------------------//
    /**
     * Remove the void heads read where a page of a known font draws a black head and no hollow
     * one.
     * <p>
     * The white gap between two black heads a third apart, crossed by a staff line or a ledger,
     * reads as a void head between them, as the small thirds of the cadenza in Liszt's third
     * Liebestraum. So does a small black head with the line above it, as the grace arpeggios of
     * Mozart's Rondo alla Turca. Such a void head, held by the stem, then beats the drawn heads.
     * <p>
     * A void head is kept when a drawn black head under it is not read as a black head, since it
     * then gives the only pitch read there.
     *
     * @param system the system to process
     */
    private static void removeVoidGhosts (SystemInfo system)
    {
        final VectorSymbols vectorSymbols = VectorSymbols.of(system.getSheet());

        if (vectorSymbols.isEmpty() || !vectorSymbols.isKnownFont()) {
            return;
        }

        final List<Inter> heads = system.getSig().inters(HeadInter.class);

        for (Inter inter : heads) {
            final Shape shape = inter.getShape();

            if (inter.isRemoved() || ((shape != Shape.NOTEHEAD_VOID)
                    && (shape != Shape.NOTEHEAD_VOID_SMALL))) {
                continue;
            }

            final Rectangle box = inter.getBounds();

            if (hasBlackTwin(inter, heads)) {
                continue; // Just the other shape read on a drawn head, left to the competition
            }

            final List<Symbol> drawn = vectorSymbols.intersected(Category.HEAD, box);

            if (drawn.stream().anyMatch(s -> s.kind() != Kind.HEAD_BLACK)) {
                continue; // A hollow head is drawn there
            }

            final Rectangle2D area = new Rectangle2D.Double(
                    box.x - 1,
                    box.y - 1,
                    box.width + 2,
                    box.height + 2);

            final List<Symbol> inside = new ArrayList<>();

            for (Symbol symbol : drawn) {
                if (area.contains(symbol.bounds().getCenterX(), symbol.bounds().getCenterY())) {
                    inside.add(symbol);
                }
            }

            // Each drawn head must be read as a black head, else the void one is its only note
            if (!inside.isEmpty() && inside.stream().allMatch(s -> isReadBlack(s, heads))) {
                if (inter.isVip()) {
                    logger.info("VIP {} is a ghost of drawn black heads", inter);
                }

                inter.remove();
            }
        }
    }

    //--------------//
    // hasBlackTwin //
    //--------------//
    /**
     * Tell whether a void head was read at the very place of a black head.
     * <p>
     * Such a void head is no ghost but the other shape tried on a drawn head. It loses to the
     * black one, unless the black one fails on its stem, as on the ledgers of a chord whose lower
     * head reads badly as a black head, or on a head shared by an up and a down stem: the void
     * head then gives the only note read there.
     *
     * @param inter the void head
     * @param heads the heads read in the system
     * @return true if a black head is centered on it
     */
    private static boolean hasBlackTwin (Inter inter,
                                         List<Inter> heads)
    {
        final Point2D center = inter.getCenter2D();
        final double margin = constants.twinMargin.getValue();

        for (Inter head : heads) {
            final Shape shape = head.getShape();

            if (!head.isRemoved() && ((shape == Shape.NOTEHEAD_BLACK)
                    || (shape == Shape.NOTEHEAD_BLACK_SMALL))) {
                final Point2D c = head.getCenter2D();

                if ((Math.abs(c.getX() - center.getX()) <= margin)
                        && (Math.abs(c.getY() - center.getY()) <= margin)) {
                    return true;
                }
            }
        }

        return false;
    }

    //-------------//
    // isReadBlack //
    //-------------//
    /**
     * Tell whether a drawn head is read as a black head.
     *
     * @param symbol the drawn head
     * @param heads  the heads read in the system
     * @return true if a black head read holds the center of the drawn one
     */
    private static boolean isReadBlack (Symbol symbol,
                                        List<Inter> heads)
    {
        final double x = symbol.bounds().getCenterX();
        final double y = symbol.bounds().getCenterY();

        for (Inter head : heads) {
            final Shape shape = head.getShape();

            if (!head.isRemoved() && ((shape == Shape.NOTEHEAD_BLACK)
                    || (shape == Shape.NOTEHEAD_BLACK_SMALL))
                    && head.getBounds().contains(x, y)) {
                return true;
            }
        }

        return false;
    }

    //--------------//
    // checkSymbols //
    //--------------//
    /**
     * Check the clefs, accidentals, dots, rests, fermatas and flags of a system against the PDF.
     * Small heads read on an accidental the PDF draws, such as the halves of a sharp, go first:
     * they came after the heads were checked.
     *
     * @param system the system to process
     */
    public static void checkSymbols (SystemInfo system)
    {
        final VectorSymbols vectorSymbols = VectorSymbols.of(system.getSheet());

        if (!vectorSymbols.isEmpty()) {
            for (Inter inter : system.getSig().inters(HeadInter.class)) {
                if ((inter.getShape() != null) && inter.getShape().isSmallHead()
                        && isOnAccidental(vectorSymbols, inter)) {
                    if (inter.isVip()) {
                        logger.info("VIP {} is a piece of an accidental", inter);
                    }

                    inter.remove();
                }
            }

            removeSlursInSymbols(system, vectorSymbols);
        }

        final List<Inter> inters = new ArrayList<>();
        inters.addAll(system.getSig().inters(ClefInter.class));
        inters.addAll(system.getSig().inters(AlterInter.class));
        inters.addAll(system.getSig().inters(AugmentationDotInter.class));
        inters.addAll(system.getSig().inters(ArticulationInter.class));
        inters.addAll(system.getSig().inters(RestInter.class));
        inters.addAll(system.getSig().inters(FermataInter.class));
        inters.addAll(system.getSig().inters(FlagInter.class));
        check(system, inters);
    }

    //----------------------//
    // removeSlursInSymbols //
    //----------------------//
    /**
     * Remove the slurs that lie within a rest, an accidental, a clef, a flag or a dynamics
     * sign the PDF draws.
     * <p>
     * The hook of an eighth or 16th rest, or the bowl of a flat, may be read as a tiny slur.
     * Linked to a nearby head, that slur wins over the symbol: the rest is lost and the notes
     * that follow it start early, as in bar 30 of Liszt's third Liebestraum, or the trailing
     * rests of Für Elise are dropped.
     *
     * @param system        the system to process
     * @param vectorSymbols the symbols drawn by the PDF
     */
    private static void removeSlursInSymbols (SystemInfo system,
                                              VectorSymbols vectorSymbols)
    {
        final double margin = system.getSheet().getScale().toPixelsDouble(
                constants.slurWidthMargin);

        for (Inter inter : system.getSig().inters(SlurInter.class)) {
            final Rectangle box = inter.getBounds();
            final Point2D center = new Point2D.Double(box.getCenterX(), box.getCenterY());

            for (Category category : new Category[] {
                    Category.REST,
                    Category.ACCIDENTAL,
                    Category.CLEF,
                    Category.FLAG,
                    Category.DYNAMICS }) {
                final boolean inside = vectorSymbols.intersected(category, box).stream().anyMatch(
                        symbol -> symbol.bounds().contains(center) && (box.width <= (symbol
                                .bounds().getWidth() + margin)));

                if (inside) {
                    if (inter.isVip()) {
                        logger.info("VIP {} lies in a drawn {}", inter, category);
                    }

                    logger.debug("{} lies in a drawn {}", inter, category);
                    inter.remove();

                    break;
                }
            }
        }
    }

    //--------//
    // kindOf //
    //--------//
    /**
     * Report the kind of drawn symbol a recognized symbol stands for.
     *
     * @param inter the recognized symbol
     * @return its kind, or null if not checked
     */
    private static Kind kindOf (Inter inter)
    {
        if (inter instanceof KeyAlterInter) {
            return null; // Key signatures are read on their own
        }

        return (inter.getShape() != null) ? kindOf(inter.getShape()) : null;
    }

    /**
     * Report the kind of drawn symbol a shape stands for.
     *
     * @param shape the recognized shape
     * @return its kind, or null if not checked
     */
    private static Kind kindOf (Shape shape)
    {
        return switch (shape) {
            case NOTEHEAD_BLACK, NOTEHEAD_BLACK_SMALL -> Kind.HEAD_BLACK;
            case NOTEHEAD_VOID, NOTEHEAD_VOID_SMALL -> Kind.HEAD_VOID;
            case WHOLE_NOTE, WHOLE_NOTE_SMALL -> Kind.HEAD_WHOLE;
            case BREVE, BREVE_SMALL -> Kind.HEAD_BREVE;
            case G_CLEF, G_CLEF_SMALL, G_CLEF_8VA, G_CLEF_8VB -> Kind.CLEF_G;
            case F_CLEF, F_CLEF_SMALL, F_CLEF_8VA, F_CLEF_8VB -> Kind.CLEF_F;
            case C_CLEF -> Kind.CLEF_C;
            case FLAT -> Kind.FLAT;
            case NATURAL -> Kind.NATURAL;
            case SHARP -> Kind.SHARP;
            case DOUBLE_SHARP -> Kind.DOUBLE_SHARP;
            case DOUBLE_FLAT -> Kind.DOUBLE_FLAT;
            case AUGMENTATION_DOT -> Kind.AUGMENTATION_DOT;
            case STACCATO -> Kind.STACCATO;
            case WHOLE_REST -> Kind.REST_WHOLE;
            case HALF_REST -> Kind.REST_HALF;
            case QUARTER_REST -> Kind.REST_QUARTER;
            case EIGHTH_REST -> Kind.REST_8TH;
            case ONE_16TH_REST -> Kind.REST_16TH;
            case ONE_32ND_REST -> Kind.REST_32ND;
            case ONE_64TH_REST -> Kind.REST_64TH;
            case FERMATA, FERMATA_BELOW -> Kind.FERMATA;
            case FLAG_1 -> Kind.FLAG_1_UP;
            case FLAG_1_DOWN -> Kind.FLAG_1_DOWN;
            case FLAG_2 -> Kind.FLAG_2_UP;
            case FLAG_2_DOWN -> Kind.FLAG_2_DOWN;
            case FLAG_3 -> Kind.FLAG_3_UP;
            case FLAG_3_DOWN -> Kind.FLAG_3_DOWN;
            case FLAG_4 -> Kind.FLAG_4_UP;
            case FLAG_4_DOWN -> Kind.FLAG_4_DOWN;
            case ACCENT -> Kind.ACCENT;
            case TENUTO -> Kind.TENUTO;
            case STACCATISSIMO, STACCATISSIMO_BELOW -> Kind.STACCATISSIMO;
            case MARCATO, MARCATO_BELOW, STRONG_ACCENT -> Kind.STRONG_ACCENT;
            default -> null;
        };
    }

    //----------//
    // sizeFits //
    //----------//
    /**
     * Whether a note head and the drawn head are both of standard size, or both small (cue
     * or grace).
     */
    private static boolean sizeFits (Inter inter,
                                     Symbol symbol)
    {
        return !(inter instanceof HeadInter) || (symbol.small() == inter.getShape().isSmallHead());
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Scale.Fraction centerMargin = new Scale.Fraction(
                0.2,
                "Margin around a symbol center to find the drawn symbol");

        private final Constant.Integer minDrawnSmallHeads = new Constant.Integer(
                "heads",
                2,
                "Minimum count of drawn small heads to trust the page for them");

        private final Scale.Fraction maxHeadShift = new Scale.Fraction(
                0.75,
                "Maximum vertical offset of a head read off a drawn head, to be moved onto it");

        private final Constant.Ratio drawnHeadGrade = new Constant.Ratio(
                0.75,
                "Grade of a head read from the drawn head only");

        private final Constant.Ratio minDrawnHeadGrade = new Constant.Ratio(
                0.65,
                "Minimum grade of the best head read on a drawn head");

        private final Scale.Fraction ledgerSideMargin = new Scale.Fraction(
                0.12,
                "Distance off a head where its ledgers are looked for");

        private final Constant.Integer twinMargin = new Constant.Integer(
                "pixels",
                2,
                "Maximum offset between the centers of a void head and a black head on one place");

        private final Constant.Ratio minClefOverlap = new Constant.Ratio(
                0.5,
                "Minimum ratio of common area to union area between a glyph and a drawn symbol");

        private final Scale.Fraction minFlagHeight = new Scale.Fraction(
                2.0,
                "Minimum height of a flag drawn by the PDF, below which it is a small note's");

        private final Scale.Fraction minTimeDigitHeight = new Scale.Fraction(
                1.5,
                "Minimum height of a time signature digit drawn by the PDF");

        private final Scale.Fraction maxTupletOffset = new Scale.Fraction(
                2.0,
                "Maximum distance from a tuplet sign read to the number a LilyPond page draws");

        private final Constant.Ratio maxGraceGap = new Constant.Ratio(
                3.0,
                "Maximum gap, in interlines, between the notes of a grace group and the next note");

        private final Constant.Integer maxGraceColumns = new Constant.Integer(
                "chords",
                4,
                "Maximum count of chords in a group of grace notes the PDF draws small");

        private final Scale.Fraction slurWidthMargin = new Scale.Fraction(
                0.25,
                "Maximum excess width of a slur over a drawn symbol it lies in");

        private final Constant.Ratio minAgreement = new Constant.Ratio(
                0.7,
                "Minimum ratio of recognized symbols drawn by the PDF to trust a category");
    }
}
