//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                 O c t a v e S h i f t I n t e r                                //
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
package org.audiveris.omr.sig.inter;

import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Glyph;
import org.audiveris.omr.glyph.GlyphFactory;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.math.PointUtil;
import org.audiveris.omr.run.Orientation;
import org.audiveris.omr.run.RunTableFactory;
import org.audiveris.omr.sheet.Part;
import org.audiveris.omr.sheet.Picture;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.StaffManager;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.vector.VectorChecker;
import org.audiveris.omr.sheet.vector.VectorSymbols;
import org.audiveris.omr.text.BlockScanner;
import org.audiveris.omr.text.TextLine;
import org.audiveris.omr.ui.action.AdvancedTopics;
import org.audiveris.omr.sheet.ui.ObjectEditor.Handle;
import org.audiveris.omr.sheet.ui.ObjectUIModel;
import org.audiveris.omr.sheet.ui.StubsController;
import org.audiveris.omr.sig.relation.Link;
import org.audiveris.omr.sig.relation.OctaveShiftChordRelation;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.sig.ui.AdditionTask;
import org.audiveris.omr.sig.ui.EditingTask;
import org.audiveris.omr.sig.ui.InterEditor;
import org.audiveris.omr.sig.ui.InterService;
import org.audiveris.omr.sig.ui.RemovalTask;
import org.audiveris.omr.sig.ui.UITask;
import org.audiveris.omr.ui.selection.EntityListEvent;
import org.audiveris.omr.ui.selection.MouseMovement;
import org.audiveris.omr.ui.selection.SelectionHint;
import org.audiveris.omr.ui.symbol.FontSymbol;
import org.audiveris.omr.ui.symbol.MusicFamily;
import org.audiveris.omr.ui.symbol.MusicFont;
import org.audiveris.omr.ui.symbol.OctaveShiftSymbol;
import static org.audiveris.omr.ui.symbol.OctaveShiftSymbol.DEFAULT_HOOK_LENGTH;
import static org.audiveris.omr.ui.symbol.OctaveShiftSymbol.DEFAULT_LINE_LENGTH;
import static org.audiveris.omr.ui.symbol.OctaveShiftSymbol.DEFAULT_THICKNESS;
import org.audiveris.omr.ui.symbol.ShapeSymbol;
import org.audiveris.omr.util.HorizontalSide;
import static org.audiveris.omr.util.HorizontalSide.*;
import org.audiveris.omr.util.Jaxb;
import static org.audiveris.omr.util.VerticalSide.*;
import org.audiveris.omr.util.WrappedBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ij.process.ByteProcessor;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.font.TextLayout;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.SwingUtilities;
import javax.xml.bind.annotation.XmlAttribute;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlIDREF;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.adapters.XmlJavaTypeAdapter;

/**
 * Class <code>OctaveShiftInter</code> represents a (physical) octave shift.
 * <p>
 * It appears as a horizontal sequence of:
 * <ol>
 * <li>A number value (8, 15 or 22),
 * <li>A horizontal dashed line,
 * <li>An optional vertical ending hook pointing up or down to the related staff.
 * </ol>
 * <img src="doc-files/OctaveShiftInter.png" alt="octave shift inter">
 * <p>
 * The vertical location of this octave shift element with respect to the related staff indicates
 * its kind (ALTA if above staff, BASSA if below staff).
 * <p>
 * Two instances of <code>OctaveShiftChordRelation</code> are expected to link this item
 * to the first and to the last embraced chords in related staff.
 * <p>
 * Since an octave shift can logically continue on succeeding stave(s), such "logical" octave shift
 * is implemented as a sequence of several "physical" OctaveShiftInter instances, one in each system
 * involved, connected via left and right extensions.
 * <br>
 * This required a specific {@link Editor} class.
 *
 * @see OctaveShiftChordRelation
 * @see OctaveShiftSymbol
 * @author Hervé Bitteur
 */
@XmlRootElement(name = "octave-shift")
public class OctaveShiftInter
        extends AbstractInter
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(OctaveShiftInter.class);

    /** Page slope from which the line of a sign is followed along the slope. */
    private static final double MIN_LINE_TILT = 0.0005;

    /** Step between the slopes tried around the page slope. */
    private static final double LINE_TILT_STEP = 0.0015;

    /** A word that is the value of an octave sign. */
    private static final Pattern OCTAVE_WORD = Pattern.compile(
            "\\(?(8|15|22)(va|vb|ma|mb|ba)?\\)?");

    /** The value of an octave sign read alone, perhaps stuck to the fingering of a note. */
    private static final Pattern DOTTED_OCTAVE_VALUE = Pattern.compile(
            "\\(?(8|15|22)(va|vb|ma|mb|ba)?\\)?[1-5]?");

    /** A word that the text recognition made of an octave value and the dashes of its line. */
    private static final Pattern DASHED_OCTAVE_WORD = Pattern.compile(
            "\\(?(8|15|22)(va|vb|ma|mb|ba)?\\)?['\"`\u2018\u2019\u201C\u201D.,_~\\-\u2013\u2014]{3,}.*");

    /** For comparing interpretations by increasing staff id. */
    public static final Comparator<Inter> byStaffId = (Inter i1,
                                                       Inter i2) -> Integer.compare(
                                                               i1.getStaff().getId(),
                                                               i2.getStaff().getId());

    //~ Instance fields ----------------------------------------------------------------------------

    // Persistent data
    //----------------

    /** The kind of this shift. */
    @XmlAttribute(name = "kind")
    private Kind kind;

    /** Horizontal line defined from value center to right end. */
    @XmlElement(name = "line")
    @XmlJavaTypeAdapter(Jaxb.Line2DAdapter.class)
    private Line2D line;

    /** Optional hook end. */
    @XmlElement(name = "hook")
    @XmlJavaTypeAdapter(Jaxb.Point2DAdapter.class)
    private Point2D hookEnd;

    /** Extension OctaveShift on left, if any (within the same sheet). */
    @XmlIDREF
    @XmlAttribute(name = "left-extension")
    private OctaveShiftInter leftExtension;

    /** Extension OctaveShift on right, if any (within the same sheet). */
    @XmlIDREF
    @XmlAttribute(name = "right-extension")
    private OctaveShiftInter rightExtension;

    // Transient data
    //---------------

    /** Width of number value symbol. */
    private double valueWidth;

    /** Height of number value symbol. */
    private double valueHeight;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * No-argument constructor needed by JAXB.
     */
    @SuppressWarnings("unchecked")
    private OctaveShiftInter ()
    {
    }

    /**
     * Creates a new <code>OctaveShiftInter</code> object.
     *
     * @param glyph underlying glyph if any
     * @param shape shift shape (OTTAVA, QUINDICESIMA or VENTIDUESIMA)
     * @param kind  shift kind (ALTA or BASSA)
     * @param grade quality
     */
    public OctaveShiftInter (Glyph glyph,
                             Shape shape,
                             Kind kind,
                             Double grade)
    {
        super(glyph, (glyph != null) ? glyph.getBounds() : null, shape, grade);
        this.kind = kind;
    }

    /**
     * Creates a new <code>OctaveShiftInter</code> object, meant for manual use.
     *
     * @param shape shift shape
     * @param grade quality
     */
    public OctaveShiftInter (Shape shape,
                             Double grade)
    {
        this(null, shape, null, grade);
    }

    /**
     * Creates a new <code>OctaveShiftInter</code> object, with all geometry parameters.
     *
     * @param shape   shift shape (OTTAVA, QUINDICESIMA or VENTIDUESIMA)
     * @param kind    shift kind (ALTA or BASSA)
     * @param line    shift horizontal line
     * @param hookEnd optional hook end point, perhaps null
     */
    protected OctaveShiftInter (Shape shape,
                                Kind kind,
                                Line2D line,
                                Point2D hookEnd)
    {
        super(null, null, shape, 1.0);
        this.kind = kind;
        this.line = line;
        this.hookEnd = hookEnd;
    }

    //~ Methods ------------------------------------------------------------------------------------

    //--------//
    // accept //
    //--------//
    @Override
    public void accept (InterVisitor visitor)
    {
        visitor.visit(this);
    }

    //-------//
    // added //
    //-------//
    @Override
    public void added ()
    {
        super.added();

        setAbnormal(true); // No chord linked yet
    }

    //-------------//
    // afterReload //
    //-------------//
    /**
     * To be called right after unmarshalling.
     *
     * @param system the containing system
     */
    public void afterReload (SystemInfo system)
    {
        try {
            computeValueDimensions(system.getSheet());
        } catch (Exception ex) {
            logger.warn("Error in " + getClass() + " afterReload() " + ex, ex);
        }
    }

    //---------------//
    // checkAbnormal //
    //---------------//
    @Override
    public boolean checkAbnormal ()
    {
        // Check if octave shift  is connected on its left side
        setAbnormal(getChord(LEFT) == null);

        return isAbnormal();
    }

    //------------------------//
    // computeValueDimensions //
    //------------------------//
    /**
     * Determine dimensions of the value box, according to OctaveShiftInter shape
     * and to sheet scale.
     *
     * @param sheet the containing sheet
     */
    private void computeValueDimensions (Sheet sheet)
    {
        final Scale scale = sheet.getScale();
        final MusicFamily family = sheet.getStub().getMusicFamily();
        final FontSymbol fs = shape.getFontSymbolByInterline(family, scale.getInterline());
        final TextLayout layout = fs.getLayout();
        final Rectangle2D symBounds = layout.getBounds();
        valueWidth = symBounds.getWidth();
        valueHeight = symBounds.getHeight();
    }

    //----------//
    // contains //
    //----------//
    @Override
    public boolean contains (Point point)
    {
        getBounds();

        if ((bounds != null) && !bounds.contains(point)) {
            return false;
        }

        if ((glyph != null) && glyph.contains(point)) {
            return true;
        }

        // Check value box
        if (getValueBox().contains(point)) {
            return true;
        }

        // Check ottava line
        if (line.ptLineDistSq(point) <= DEFAULT_THICKNESS * DEFAULT_THICKNESS) {
            return true;
        }

        if (hookEnd != null) {
            // Check ottava ending hook
            final Line2D hook = new Line2D.Double(line.getP2(), hookEnd);

            if (hook.ptLineDistSq(point) <= DEFAULT_THICKNESS * DEFAULT_THICKNESS) {
                return true;
            }
        }

        return false;
    }

    //------------//
    // deriveFrom //
    //------------//
    @Override
    public boolean deriveFrom (ShapeSymbol symbol,
                               Sheet sheet,
                               MusicFont font,
                               Point dropLocation)
    {
        final OctaveShiftSymbol octaveShiftSymbol = (OctaveShiftSymbol) symbol;
        final Model model = octaveShiftSymbol.getModel(font, dropLocation);

        if (line == null) {
            final TextLayout layout = font.layoutShapeByCode(octaveShiftSymbol.getShape());
            final Rectangle2D symBounds = layout.getBounds();
            valueWidth = symBounds.getWidth();
            valueHeight = symBounds.getHeight();
        }

        line = new Line2D.Double(model.p1, model.p2);
        hookEnd = new Point2D.Double(model.hookEnd.getX(), model.hookEnd.getY());

        if (staff != null) {
            determineKindAndHook(line, staff);
        }

        setBounds(null); // To reset cached value

        return true;
    }

    //----------------------//
    // determineKindAndHook //
    //----------------------//
    /**
     * Set OctaveShiftInter kind and hookEnd, depending on position relative to the staff.
     *
     * @param line  instance line
     * @param staff related staff
     */
    private void determineKindAndHook (Line2D line,
                                       Staff staff)
    {
        final double x = line.getX1();

        if ((x >= staff.getAbscissa(HorizontalSide.LEFT) && (x <= staff.getAbscissa(
                HorizontalSide.RIGHT)))) {
            // Vertical direction from ottava sign to staff
            final double y = line.getY1();
            final int toStaff = Integer.signum((int) (staff.getMidLine().yAt(y) - y));
            kind = (toStaff > 0) ? Kind.ALTA : Kind.BASSA;
            hookEnd = new Point2D.Double(line.getX2(), line.getY2() + toStaff * getHookLg());
        } else {
            hookEnd = null;
        }
    }

    //-----------//
    // getBounds //
    //-----------//
    @Override
    public Rectangle getBounds ()
    {
        if (bounds != null) {
            return new Rectangle(bounds);
        }

        final Rectangle box = line.getBounds();

        if (hookEnd != null) {
            box.add(hookEnd);
        }

        box.add(getValueBox());

        return new Rectangle(bounds = box);
    }

    //----------//
    // getChord //
    //----------//
    /**
     * Report the chord, if any, embraced on the specified side.
     *
     * @param side the desired side
     * @return the connected chord on this side, if any
     */
    public AbstractChordInter getChord (HorizontalSide side)
    {
        final OctaveShiftChordRelation rel = getChordRelation(side);

        if (rel != null) {
            return (AbstractChordInter) sig.getOppositeInter(this, rel);
        }

        return null;
    }

    //------------------//
    // getChordRelation //
    //------------------//
    /**
     * Report the relation to chord, if any, on the specified side.
     *
     * @param side the desired side
     * @return the relation found or null
     */
    public OctaveShiftChordRelation getChordRelation (HorizontalSide side)
    {
        for (Relation rel : sig.getRelations(this, OctaveShiftChordRelation.class)) {
            OctaveShiftChordRelation oscRel = (OctaveShiftChordRelation) rel;

            if (oscRel.getSide() == side) {
                return oscRel;
            }
        }

        return null;
    }

    //------------//
    // getDetails //
    //------------//
    @Override
    public String getDetails ()
    {
        final StringBuilder sb = new StringBuilder(super.getDetails());

        for (HorizontalSide side : HorizontalSide.values()) {
            final OctaveShiftInter ext = getExtension(side);

            if (ext != null) {
                sb.append((sb.length() != 0) ? " " : "");
                sb.append(side).append("-extension: #").append(ext.getId());
            }
        }

        return sb.toString();
    }

    //-----------//
    // getEditor //
    //-----------//
    @Override
    public InterEditor getEditor ()
    {
        return new Editor(this);
    }

    //--------------//
    // getExtension //
    //--------------//
    /**
     * Report extension if any on the provided side.
     *
     * @param side LEFT or RIGHT
     * @return the extension, perhaps null
     */
    public OctaveShiftInter getExtension (HorizontalSide side)
    {
        return switch (side) {
            case null -> throw new NullPointerException(
                    "No side provided for OctaveShift getExtension");
            case LEFT -> leftExtension;
            case RIGHT -> rightExtension;
        };
    }

    //-------------//
    // getHookCopy //
    //-------------//
    /**
     * Report a COPY of the hook end.
     *
     * @return COPY of hook end
     */
    public Point2D getHookCopy ()
    {
        return (hookEnd != null) ? new Point2D.Double(hookEnd.getX(), hookEnd.getY()) : null;
    }

    //-----------//
    // getHookLg //
    //-----------//
    /**
     * Report the length of an ending hook.
     *
     * @return hook length in pixels
     */
    private int getHookLg ()
    {
        final Scale scale = staff.getSystem().getSheet().getScale();
        return scale.toPixels(DEFAULT_HOOK_LENGTH);
    }

    //---------//
    // getKind //
    //---------//
    public Kind getKind ()
    {
        return kind;
    }

    //---------//
    // getLine //
    //---------//
    /**
     * Report the octave shift horizontal line.
     *
     * @return the (live) line
     */
    public Line2D getLine ()
    {
        return line;
    }

    //-------------------//
    // getRelationCenter //
    //-------------------//
    @Override
    public Point2D getRelationCenter ()
    {
        return line.getP1();
    }

    //-------------------//
    // getRelationCenter //
    //-------------------//
    /**
     * We use a different relation center, depending upon the octave shift provided side.
     *
     * @param relation the relation instance
     * @return left or right end of line
     */
    @Override
    public Point2D getRelationCenter (Relation relation)
    {
        if (relation instanceof OctaveShiftChordRelation osr) {
            return switch (osr.getSide()) {
                case LEFT -> line.getP1();
                case RIGHT -> line.getP2();
            };
        } else {
            return getRelationCenter();
        }
    }

    //-------------//
    // getSequence //
    //-------------//
    /**
     * Build the whole sequence of (physical) OctaveShiftInter instances that compose
     * a (logical) octave shift.
     * <p>
     * This is done by using the existing leftExtension and rightExtension pointers.
     *
     * @return the sequence of OctaveShiftInter's
     */
    private List<OctaveShiftInter> getSequence ()
    {
        final List<OctaveShiftInter> list = new ArrayList<>();
        list.add(this);

        for (HorizontalSide side : HorizontalSide.values()) {
            OctaveShiftInter other = getExtension(side);

            while (other != null) {
                if (side == LEFT) {
                    list.add(0, other);
                } else {
                    list.add(other);
                }

                other = other.getExtension(side);
            }
        }

        return list;
    }

    //----------//
    // getShift //
    //----------//
    /**
     * Report the effective shift, stated in an algebraic number of octaves.
     *
     * @return +/- 1,2,3
     */
    public Integer getShift ()
    {
        final int sign = (kind == Kind.ALTA) ? 1 : -1;

        return switch (shape) {
            case OTTAVA -> sign * 1;
            case QUINDICESIMA -> sign * 2;
            case VENTIDUESIMA -> sign * 3;
            default -> null; // Should not occur!
        };
    }

    //----------//
    // getValue //
    //----------//
    /**
     * Report the number that appears in value box.
     *
     * @return numeric value
     */
    public Integer getValue ()
    {
        return switch (shape) {
            case OTTAVA -> 8;
            case QUINDICESIMA -> 15;
            case VENTIDUESIMA -> 22;
            default -> null; // Should not occur!
        };
    }

    //-------------//
    // getValueBox //
    //-------------//
    /**
     * Report the bounding box around the value symbol of the OctaveShiftInter at hand.
     *
     * @return bounds of the 8/15/22 number
     */
    private Rectangle2D getValueBox ()
    {
        return new Rectangle2D.Double(
                line.getX1() - valueWidth / 2.0,
                line.getY1() - valueHeight / 2.0,
                valueWidth,
                valueHeight);
    }

    //-----------//
    // internals //
    //-----------//
    @Override
    protected String internals ()
    {
        final StringBuilder sb = new StringBuilder(super.internals());

        if (kind != null) {
            sb.append(" ").append(kind);
        }

        return sb.toString();
    }

    //-------------//
    // lookupLinks //
    //-------------//
    /**
     * Try to detect the links between this OctaveShift instance and first chord on left side
     * plus last chord on right side in the related staff.
     *
     * @param staffChords ordered collection of chords in related staff
     * @return the pair of links found, perhaps empty
     */
    private List<Link> lookupLinks (List<AbstractChordInter> staffChords)
    {
        if (staffChords.isEmpty()) {
            return Collections.emptyList();
        }

        final List<Link> links = new ArrayList<>();
        final int last = staffChords.size() - 1;
        links.add(new Link(staffChords.get(0), new OctaveShiftChordRelation(LEFT), true));
        links.add(new Link(staffChords.get(last), new OctaveShiftChordRelation(RIGHT), true));

        return links;
    }

    //---------//
    // preEdit //
    //---------//
    @Override
    public List<? extends UITask> preEdit (InterEditor interEditor)
    {
        final Editor editor = (Editor) interEditor;
        final List<UITask> tasks = new ArrayList<>();

        // Editings
        final Set<OctaveShiftInter> editedKeys = new LinkedHashSet<>(editor.models.keySet());
        editedKeys.retainAll(editor.originalSeq);
        for (OctaveShiftInter os : editedKeys) {
            final SystemInfo system = os.staff.getSystem();
            final Collection<Link> links = os.searchLinks(system);
            final Collection<Link> unlinks = os.searchUnlinks(system, links);
            tasks.add(new EditingTask(editor.getMiniEditor(os), links, unlinks));
        }

        // Removals
        final Set<OctaveShiftInter> removedKeys = new LinkedHashSet<>(editor.originalSeq);
        removedKeys.removeAll(editor.models.keySet());
        for (OctaveShiftInter os : removedKeys) {
            tasks.add(new RemovalTask(os, editor.links.get(os)));
            editor.links.put(os, null); // It's safer to clean this immediately after use!
        }

        // Additions
        final Set<OctaveShiftInter> addedKeys = new LinkedHashSet<>(editor.models.keySet());
        addedKeys.removeAll(editor.originalSeq);
        for (OctaveShiftInter os : addedKeys) {
            final SystemInfo system = os.staff.getSystem();
            final Collection<Link> links = os.searchLinks(system);
            tasks.add(new AdditionTask(system.getSig(), os, os.getBounds(), links));
        }

        return tasks;
    }

    //-----------//
    // preRemove //
    //-----------//
    /**
     * Removing this (physical) octave shift means removing the whole (logical) sequence.
     *
     * @param cancel not used
     * @return the whole sequence
     */
    @Override
    public Set<? extends Inter> preRemove (WrappedBoolean cancel)
    {
        return new LinkedHashSet<>(getSequence());
    }

    //-------------//
    // searchLinks //
    //-------------//
    @Override
    public Collection<Link> searchLinks (SystemInfo system)
    {
        if (staff == null) {
            return Collections.emptyList();
        }

        // A chord under the value sign is shifted as well: a grace note may stand right there,
        // before the dashes, as the grace E natural opening the 8va of bar 257 of Chopin's
        // first Ballade, which would sound an octave low
        final double left = (bounds != null) ? Math.min(line.getX1(), bounds.x) : line.getX1();
        final List<AbstractChordInter> staffChords = staff.getChords();
        for (Iterator<AbstractChordInter> it = staffChords.iterator(); it.hasNext();) {
            final AbstractChordInter chord = it.next();
            final Point center = chord.getCenter();

            if (center.x < left || center.x > line.getX2()) {
                it.remove();
            }
        }

        // The line shifts notes: it ends on a chord of heads. A rest candidate read under it, as
        // the weak sixteenth rest read near the hook of bar 58 of Chopin's Etude op. 10 no. 5,
        // would take the link with it when dropped, leaving the line one chord long
        staffChords.removeIf(chord -> chord instanceof RestChordInter);

        Collections.sort(staffChords, Inters.byAbscissa);

        return lookupLinks(staffChords);
    }

    //---------------//
    // searchUnlinks //
    //---------------//
    @Override
    public Collection<Link> searchUnlinks (SystemInfo system,
                                           Collection<Link> links)
    {
        return searchObsoletelinks(links, OctaveShiftChordRelation.class);
    }

    //--------------//
    // setExtension //
    //--------------//
    /**
     * Set extension on the provided side.
     *
     * @param side  LEFT or RIGHT
     * @param other extension, perhaps null
     */
    public void setExtension (HorizontalSide side,
                              OctaveShiftInter other)
    {
        switch (side) {
            case null -> throw new NullPointerException(
                    "No side provided for OctaveShift setExtension");
            case LEFT -> leftExtension = other;
            case RIGHT -> rightExtension = other;
        }
    }

    //----------//
    // setGlyph //
    //----------//
    @Override
    public void setGlyph (Glyph glyph)
    {
        super.setGlyph(glyph);

        if ((line == null) && (glyph != null) && (bounds != null)) {
            // Compute a not too bad line chunk
            final Sheet sheet = StubsController.getInstance().getSelectedStub().getSheet();
            computeValueDimensions(sheet);

            final Point p1 = getCenterLeft();
            p1.x += (int) Math.rint(valueWidth / 2.0);
            final int lg = sheet.getScale().toPixels(DEFAULT_LINE_LENGTH);
            final Point2D p2 = new Point2D.Double(p1.x + lg, p1.y);
            line = new Line2D.Double(p1, p2);
        }
    }

    //-------------//
    // setHookCopy //
    //-------------//
    /**
     * Assign a COPY to the hook end.
     *
     * @param hookEnd the new hook end, perhaps null
     */
    public void setHookCopy (Point2D hookEnd)
    {
        this.hookEnd = hookEnd != null ? new Point2D.Double(hookEnd.getX(), hookEnd.getY()) : null;
    }

    //----------//
    // setStaff //
    //----------//
    @Override
    public void setStaff (Staff staff)
    {
        super.setStaff(staff);

        // Kind?
        if ((kind == null) && (staff != null) && (bounds != null) && (shape != null)) {
            determineKindAndHook(line, staff);
        }
    }

    //~ Static Methods -----------------------------------------------------------------------------

    //--------//
    // create //
    //--------//
    /**
     * (Try to) create an instance of OctaveShiftInter.
     * <p>
     * TODO: this is a VERY PRELIMINARY implementation!
     *
     * @param glyph        the underlying glyph (just the value part, with no dash part)
     * @param shape        OTTAVA, QUINDICESIMA or VENTIDUESIMA
     * @param grade        interpretation quality
     * @param closestStaff closest staff, which may not be the right one!
     * @return the created instance or null
     */
    public static Inter create (Glyph glyph,
                                Shape shape,
                                double grade,
                                Staff closestStaff)
    {
        return create(glyph, shape, grade, closestStaff, true);
    }

    /**
     * (Try to) create an instance of OctaveShiftInter.
     *
     * @param glyph        the underlying glyph (just the value part, with no dash part)
     * @param shape        OTTAVA, QUINDICESIMA or VENTIDUESIMA
     * @param grade        interpretation quality
     * @param closestStaff closest staff, which may not be the right one!
     * @param checkText    true to discard a glyph better read as a character of text
     * @return the created instance or null
     */
    private static Inter create (Glyph glyph,
                                 Shape shape,
                                 double grade,
                                 Staff closestStaff,
                                 boolean checkText)
    {
        // Item cannot be located within staff height
        final Point center = glyph.getCenter();

        if (closestStaff.distanceTo(center) <= 0) {
            return null;
        }

        final Sheet sheet = closestStaff.getSystem().getSheet();

        // A sign between two systems is read in each: only one of them gets it
        final Staff staff = getOwnerStaff(glyph, sheet);

        if (staff.getSystem() != closestStaff.getSystem()) {
            logger.debug("OctaveShift value {} belongs to {}, discarded", glyph, staff);
            return null;
        }

        if (checkText && isWithinText(glyph, sheet)) {
            logger.debug("OctaveShift value {} is a character of text, discarded", glyph);
            return null;
        }

        final OctaveShiftInter os = new OctaveShiftInter(glyph, shape, null, grade);
        final Scale scale = sheet.getScale();
        final int lineLg = scale.toPixels(DEFAULT_LINE_LENGTH);

        // The line runs over all the notes to shift, often across the whole staff
        final Integer end = lineEnd(
                sheet.getPicture().getSource(Picture.SourceKey.BINARY),
                glyph.getBounds(),
                scale.getInterline(),
                staff.getAbscissa(HorizontalSide.RIGHT),
                sheet.getSkew().getSlope());
        final int x2 = (end != null) ? Math.max(end, center.x + lineLg) : center.x + lineLg;
        os.line = new Line2D.Double(center, new Point(x2, center.y));
        os.setStaff(staff);

        return os;
    }

    //-----------//
    // fromDrawn //
    //-----------//
    /**
     * Read the octave signs a vector PDF draws in a system where none was recognized: the
     * value of the sign, from the black pixels within its drawn bounds, followed along its line.
     *
     * @param system the system to process
     */
    public static void fromDrawn (SystemInfo system)
    {
        final Sheet sheet = system.getSheet();
        final int margin = sheet.getScale().getInterline() / 2;
        final List<Inter> known = system.getSig().inters(OctaveShiftInter.class);
        final Map<Glyph, VectorSymbols.Kind> drawn = new LinkedHashMap<>();
        final List<Rectangle> drawnBoxes = new ArrayList<>();

        for (Map.Entry<Glyph, VectorSymbols.Kind> entry : VectorChecker.drawnOctaves(system)
                .entrySet()) {
            final Glyph glyph = entry.getKey();
            final Staff staff = system.getClosestStaff(glyph.getCenter2D());

            if (staff == null) {
                continue;
            }

            // A sign is drawn there, even a lone value whose line cannot be followed
            final Rectangle around = glyph.getBounds();
            around.grow(margin, margin);
            drawnBoxes.add(around);

            // A lone italic value may as well be the number of a tuplet: not read on its own
            final VectorSymbols.Kind kind = entry.getValue();

            if (((kind == VectorSymbols.Kind.OCTAVE_8_BARE)
                    || (kind == VectorSymbols.Kind.OCTAVE_15_BARE)) && !isBareSign(glyph, sheet,
                            staff)) {
                continue;
            }

            drawn.put(glyph, kind);
        }

        // On a page whose symbols are all read from the PDF, a sign recognized where none is
        // drawn is a word, as the "dim." under the bass of bar 204 of Beethoven's Pathetique,
        // read as a 15: it would shift the notes under it two octaves.
        if (VectorSymbols.of(sheet).isFullFont()) {
            for (Inter os : new ArrayList<>(known)) {
                final Rectangle value = (os.getGlyph() != null) ? os.getGlyph().getBounds()
                        : os.getBounds();

                if (drawnBoxes.stream().noneMatch(box -> box.intersects(value))) {
                    if (os.isVip()) {
                        logger.info("VIP {} not drawn", os);
                    }

                    logger.debug("{} not drawn", os);
                    os.remove();
                    known.remove(os);
                }
            }
        }

        for (Map.Entry<Glyph, VectorSymbols.Kind> entry : drawn.entrySet()) {
            final Glyph glyph = entry.getKey();
            final Rectangle around = glyph.getBounds();
            around.grow(margin, margin);

            final Staff staff = system.getClosestStaff(glyph.getCenter2D());
            final VectorSymbols.Kind kind = entry.getValue();

            // A sign already recognized there is confirmed: the value of a weak one may get
            // purged otherwise. Its bounds take its line in, so compare with its value.
            final List<Inter> there = known.stream().filter(
                    os -> ((os.getGlyph() != null) ? os.getGlyph().getBounds() : os.getBounds())
                            .intersects(around)).toList();

            if (!there.isEmpty()) {
                for (Inter os : there) {
                    os.setGrade(Math.max(os.getGrade(), constants.drawnGrade.getValue()));
                }

                continue;
            }

            final Shape shape = switch (kind) {
                case OCTAVE_15, OCTAVE_15_BARE -> Shape.QUINDICESIMA;
                case OCTAVE_22 -> Shape.VENTIDUESIMA;
                default -> Shape.OTTAVA;
            };

            final Inter os = create(glyph, shape, constants.drawnGrade.getValue(), staff, false);

            if (os != null) {
                logger.debug("{} read from the PDF", os);
                system.getSig().addVertex(os);
                known.add(os);
            }
        }
    }

    //------------//
    // isBareSign //
    //------------//
    /**
     * Whether a lone value is an octave sign: a dashed line runs from it for at least two
     * interlines. A solid one is rather a hairpin starting by a tuplet number, or the bracket
     * of a tuplet, which may slant away from the value: so the dashes are counted, as runs of
     * inked columns around the middle of the value, about one per interline.
     */
    private static boolean isBareSign (Glyph glyph,
                                       Sheet sheet,
                                       Staff staff)
    {
        final ByteProcessor buf = sheet.getPicture().getSource(Picture.SourceKey.BINARY);
        final int interline = sheet.getScale().getInterline();
        final Rectangle box = glyph.getBounds();
        final int x1 = box.x + box.width;
        final Integer end = lineEnd(
                buf,
                box,
                interline,
                staff.getAbscissa(HorizontalSide.RIGHT),
                sheet.getSkew().getSlope());

        if ((end == null) || ((end - x1) < (2 * interline))) {
            return false;
        }

        // Runs of inked columns along the line, around the middle of the value
        final int y0 = Math.max(0, box.y + (box.height / 2) - (interline / 2));
        final int y1 = Math.min(buf.getHeight() - 1, box.y + (box.height / 2) + (interline / 2));
        int runs = 0;
        int blank = 2;

        for (int x = x1 + 1; x < end; x++) {
            boolean ink = false;

            for (int y = y0; y <= y1; y++) {
                if (buf.get(x, y) == 0) {
                    ink = true;
                    break;
                }
            }

            if (ink) {
                if (blank >= 2) {
                    runs++;
                }

                blank = 0;
            } else {
                blank++;
            }
        }

        return runs >= (constants.minDashesPerInterline.getValue() * (end - x1) / interline);
    }

    //-----------//
    // fromWords //
    //-----------//
    /**
     * Read as octave signs the words "8", "8va", "15ma"... of a system that stand alone
     * before a line: the text recognition took their value for a word, and the sign was
     * lost with the shift of every note under its line.
     *
     * @param system the system to process
     */
    public static void fromWords (SystemInfo system)
    {
        final Sheet sheet = system.getSheet();
        final ByteProcessor buf = sheet.getPicture().getSource(Picture.SourceKey.BINARY);
        final int interline = sheet.getScale().getInterline();

        for (Inter inter : system.getSig().inters(WordInter.class)) {
            final WordInter word = (WordInter) inter;
            final InterEnsemble sentence = word.getEnsemble();
            Matcher matcher = OCTAVE_WORD.matcher(word.getValue());
            Glyph glyph = word.getGlyph();

            if (glyph == null) {
                continue;
            }

            if (matcher.matches()) {
                if ((sentence != null) && (sentence.getMembers().size() > 1)) {
                    continue;
                }
            } else {
                // The value may come with the dashes of its line, and with what lies beyond
                matcher = DASHED_OCTAVE_WORD.matcher(word.getValue());

                if (!matcher.matches() || ((glyph = leadingPiece(glyph, word.getValue(), sheet)) == null)) {
                    continue;
                }
            }

            final Staff staff = getOwnerStaff(glyph, sheet);
            final SystemInfo owner = ownerSystem(staff, system);

            if (owner == null) {
                continue;
            }

            final Rectangle box = glyph.getBounds();
            final Integer end = lineEnd(
                    buf,
                    box,
                    interline,
                    staff.getAbscissa(HorizontalSide.RIGHT),
                    sheet.getSkew().getSlope());

            if ((end == null) || (end - (box.x + box.width) < 2 * interline)) {
                continue;
            }

            final Shape shape = switch (matcher.group(1)) {
                case "15" -> Shape.QUINDICESIMA;
                case "22" -> Shape.VENTIDUESIMA;
                default -> Shape.OTTAVA;
            };

            final Inter os = create(glyph, shape, word.getGrade(), staff);

            if (os != null) {
                logger.debug("{} read as {}", word, os);
                word.remove();
                owner.getSig().addVertex(os);
            }
        }
    }

    //------------//
    // fromDashes //
    //------------//
    /**
     * Read the octave signs of a system whose value neither the classifier nor the text
     * recognition of the whole page could read: a dotted line runs right of the value, so the
     * value glyph is taken alone, just left of the line, and recognized as text.
     * <p>
     * The text recognition of the whole page depends on all the symbols found there, so it may
     * miss a value one run and read it another: here it only depends on the sign itself.
     *
     * @param system the system to process
     */
    public static void fromDashes (SystemInfo system)
    {
        final Sheet sheet = system.getSheet();
        final ByteProcessor buf = sheet.getPicture().getSource(Picture.SourceKey.BINARY);

        if (buf == null) {
            return;
        }

        final int interline = sheet.getScale().getInterline();
        int scans = 0;

        for (Point start : dottedLineStarts(buf, system.getBounds(), interline)) {
            if (scans >= constants.maxDottedScans.getValue()) {
                break;
            }

            final Glyph glyph = valuePiece(buf, start, interline, sheet);

            if (glyph == null) {
                continue;
            }

            final Staff staff = getOwnerStaff(glyph, sheet);
            final SystemInfo owner = ownerSystem(staff, system);

            if (owner == null) {
                continue;
            }

            // A sign already there is just confirmed: a weak one may get purged otherwise
            final Rectangle box = glyph.getBounds();
            final List<Inter> there = owner.getSig().inters(OctaveShiftInter.class).stream()
                    .filter(
                            os -> ((os.getGlyph() != null) ? os.getGlyph().getBounds() : os
                                    .getBounds()).intersects(box)).toList();

            scans++;

            final List<TextLine> lines = new BlockScanner(sheet).scanBuffer(
                    glyph.getBuffer(),
                    sheet.getStub().getOcrLanguages(),
                    glyph.getId());

            if (lines.size() != 1) {
                continue;
            }

            final TextLine line = lines.get(0);
            final Matcher matcher = DOTTED_OCTAVE_VALUE.matcher(line.getValue().replaceAll(
                    "\\s",
                    ""));

            if (!matcher.matches()) {
                continue;
            }

            final Shape shape = switch (matcher.group(1)) {
                case "15" -> Shape.QUINDICESIMA;
                case "22" -> Shape.VENTIDUESIMA;
                default -> Shape.OTTAVA;
            };

            final Double confidence = line.getConfidence();
            final double grade = Math.max(
                    constants.minDottedGrade.getValue(),
                    (confidence != null) ? confidence : 0);

            if (!there.isEmpty()) {
                for (Inter os : there) {
                    os.setGrade(Math.max(os.getGrade(), grade));
                }

                removeValueWords(system, box, interline);

                continue;
            }

            final Inter os = create(glyph, shape, grade, staff);

            if (os != null) {
                logger.debug("{} read left of a dotted line", os);
                removeValueWords(system, box, interline);
                owner.getSig().addVertex(os);
            }
        }
    }

    //------------------//
    // removeValueWords //
    //------------------//
    /**
     * Remove the words that the text recognition of the page made of an octave sign: the word
     * over its value, and the words of its dots right after it, mostly punctuation.
     *
     * @param system    the system where the words were read
     * @param box       the value bounds
     * @param interline the staff interline
     */
    private static void removeValueWords (SystemInfo system,
                                          Rectangle box,
                                          int interline)
    {
        for (Inter inter : system.getSig().inters(WordInter.class)) {
            final WordInter word = (WordInter) inter;

            if (word.isRemoved() || !word.getBounds().intersects(box)) {
                continue;
            }

            final InterEnsemble sentence = word.getEnsemble();
            word.remove();

            if (sentence == null) {
                continue;
            }

            for (Inter member : new ArrayList<>(sentence.getMembers())) {
                final Rectangle b = member.getBounds();

                if ((member instanceof WordInter dots) && (b.x >= box.x + box.width) && ((b.x - (box.x
                        + box.width)) <= interline) && isPunctuation(dots.getValue())) {
                    dots.remove();
                }
            }

            if (sentence.getMembers().isEmpty()) {
                sentence.remove();
            }
        }
    }

    //---------------//
    // isPunctuation //
    //---------------//
    /**
     * Tell whether a word value is made mostly of signs other than letters and digits.
     */
    private static boolean isPunctuation (String value)
    {
        if (value.isEmpty()) {
            return false;
        }

        final long others = value.chars().filter(c -> !Character.isLetterOrDigit(c)).count();

        return others >= constants.minPunctuationRatio.getValue() * value.length();
    }

    //------------//
    // valuePiece //
    //------------//
    /**
     * Retrieve the value glyph that a dotted line starts from: the tall piece of ink nearest
     * left of the line start, across the line ordinate, with the pieces just left of it, as the
     * "1" of "15". A fingering between the value and the line is too small to be taken.
     * <p>
     * When no such piece ends near the line, the value may be printed with its italic suffix, as
     * "8va": the letters, shorter than a digit, lie between the value and the line, and are
     * taken with the value.
     *
     * @param buf       the binary image
     * @param start     the line start
     * @param interline the staff interline
     * @param sheet     the containing sheet
     * @return the registered value glyph, or null
     */
    private static Glyph valuePiece (ByteProcessor buf,
                                     Point start,
                                     int interline,
                                     Sheet sheet)
    {
        final Rectangle region = new Rectangle(
                start.x - (6 * interline),
                start.y - (2 * interline),
                (6 * interline) + (interline / 2),
                4 * interline).intersection(new Rectangle(0, 0, buf.getWidth(), buf.getHeight()));

        if (region.isEmpty()) {
            return null;
        }

        final ByteProcessor crop;

        synchronized (buf) {
            buf.setRoi(region);
            crop = (ByteProcessor) buf.crop();
            buf.resetRoi();
        }

        List<Glyph> pieces = GlyphFactory.buildGlyphs(
                new RunTableFactory(Orientation.VERTICAL).createTable(crop),
                region.getLocation());
        final double minHeight = constants.minDottedValueHeight.getValue() * interline;
        final double maxHeight = constants.maxDottedValueHeight.getValue() * interline;
        final double maxWidth = constants.maxDottedValueWidth.getValue() * interline;
        final List<Glyph> letters = new ArrayList<>();
        Glyph best = valueDigit(pieces, start, interline, letters);

        if (best == null) {
            // A slur may touch the value: its long rows are erased
            pieces = GlyphFactory.buildGlyphs(
                    new RunTableFactory(Orientation.VERTICAL).createTable(longRowsErased(
                            crop,
                            (int) Math.ceil(maxWidth))),
                    region.getLocation());
            best = valueDigit(pieces, start, interline, letters);
        }

        if (best == null) {
            return null;
        }

        // A value of two digits
        final List<Glyph> parts = new ArrayList<>(List.of(best));
        parts.addAll(letters);
        final Rectangle bestBox = best.getBounds();
        final int maxGap = (int) Math.ceil(constants.maxDigitGap.getValue() * interline);

        for (Glyph piece : pieces) {
            final Rectangle b = piece.getBounds();

            if ((piece != best) && (b.x + b.width <= bestBox.x) && (bestBox.x - (b.x + b.width)
                    <= maxGap) && (b.height >= minHeight) && (b.height <= maxHeight)
                    && (b.width <= maxWidth) && (b.y < bestBox.y + bestBox.height)
                    && (b.y + b.height > bestBox.y)) {
                parts.add(piece);
            }
        }

        final Glyph value = (parts.size() == 1) ? best : GlyphFactory.buildGlyph(parts);

        return sheet.getGlyphIndex().registerOriginal(value);
    }

    //------------//
    // valueDigit //
    //------------//
    /**
     * Select the tall piece of ink nearest left of a dotted line start, across its ordinate,
     * past the letters of a suffix if any.
     *
     * @param pieces    the candidate pieces
     * @param start     the line start
     * @param interline the staff interline
     * @param letters   (output) the suffix letters found, if any
     * @return the selected piece, or null
     */
    private static Glyph valueDigit (List<Glyph> pieces,
                                     Point start,
                                     int interline,
                                     List<Glyph> letters)
    {
        final double minHeight = constants.minDottedValueHeight.getValue() * interline;
        final double maxHeight = constants.maxDottedValueHeight.getValue() * interline;
        final double maxWidth = constants.maxDottedValueWidth.getValue() * interline;
        letters.clear();
        Glyph best = rightmostPiece(
                pieces,
                start.y,
                start.x,
                2 * interline,
                minHeight,
                maxHeight,
                maxWidth,
                interline);

        if (best == null) {
            // The value may come with its suffix: at most two letters, shorter than a digit
            final double minLetterHeight = constants.minSuffixHeight.getValue() * interline;
            final double maxLetterWidth = constants.maxValueWidth.getValue() * interline;
            int anchor = start.x;

            while (letters.size() < 2) {
                final Glyph letter = rightmostPiece(
                        pieces,
                        start.y,
                        anchor,
                        interline,
                        minLetterHeight,
                        minHeight - 1,
                        maxLetterWidth,
                        interline);

                if ((letter == null) || letters.contains(letter)) {
                    break;
                }

                letters.add(letter);
                anchor = letter.getLeft();
            }

            if (letters.isEmpty()) {
                return null;
            }

            best = rightmostPiece(
                    pieces,
                    start.y,
                    anchor,
                    interline,
                    minHeight,
                    maxHeight,
                    maxWidth,
                    interline);

            if (best == null) {
                return null;
            }
        }

        return best;
    }

    //----------------//
    // longRowsErased //
    //----------------//
    /**
     * Copy an image without its horizontal runs longer than a value digit, as a slur.
     *
     * @param img    the binary image
     * @param maxRun the maximum length of a run kept
     * @return the image copy
     */
    private static ByteProcessor longRowsErased (ByteProcessor img,
                                                 int maxRun)
    {
        final ByteProcessor copy = (ByteProcessor) img.duplicate();
        final int w = img.getWidth();

        for (int y = 0; y < img.getHeight(); y++) {
            int x = 0;

            while (x < w) {
                if (img.get(x, y) != 0) {
                    x++;
                    continue;
                }

                int end = x;

                while ((end < w) && (img.get(end, y) == 0)) {
                    end++;
                }

                if ((end - x) > maxRun) {
                    for (int i = x; i < end; i++) {
                        copy.set(i, y, 255);
                    }
                }

                x = end;
            }
        }

        return copy;
    }

    //---------------//
    // rightmostPiece //
    //---------------//
    /**
     * Report the piece of ink, among the provided ones, that ends nearest left of an abscissa,
     * across the line ordinate, within the provided size limits.
     *
     * @param pieces    the candidate pieces
     * @param lineY     the line ordinate
     * @param anchor    the abscissa that the piece must end near
     * @param maxGap    the maximum gap from the piece right end to the anchor
     * @param minHeight the minimum piece height
     * @param maxHeight the maximum piece height
     * @param maxWidth  the maximum piece width
     * @param interline the staff interline
     * @return the piece found, or null
     */
    private static Glyph rightmostPiece (List<Glyph> pieces,
                                         int lineY,
                                         int anchor,
                                         int maxGap,
                                         double minHeight,
                                         double maxHeight,
                                         double maxWidth,
                                         int interline)
    {
        Glyph best = null;

        for (Glyph piece : pieces) {
            final Rectangle b = piece.getBounds();
            final int right = b.x + b.width;

            if ((b.height < minHeight) || (b.height > maxHeight) || (b.width > maxWidth)
                    || (b.y > lineY + (interline / 2)) || (b.y + b.height < lineY)
                    || (right > anchor + (interline / 2)) || (right < anchor - maxGap)) {
                continue;
            }

            if ((best == null) || (right > (best.getLeft() + best.getWidth()))) {
                best = piece;
            }
        }

        return best;
    }

    //------------------//
    // dottedLineStarts //
    //------------------//
    /**
     * Report where the dotted lines of a region start: rows of small isolated dots or dashes,
     * at most an interline apart, over several interlines. A note crossing a line may cut it on
     * some rows: the pieces of a line found on nearby rows are merged. Within a line, a dash may
     * be stuck to a speck of noise on a scan: a run up to twice the dash length goes on with it.
     *
     * @param buf       the binary image
     * @param region    the region to browse
     * @param interline the staff interline
     * @return the left end of each line, one per line
     */
    private static List<Point> dottedLineStarts (ByteProcessor buf,
                                                 Rectangle region,
                                                 int interline)
    {
        final int width = buf.getWidth();
        final int height = buf.getHeight();
        final int clearance = Math.max(2, interline / 4);
        final int maxDash = (int) Math.ceil(constants.maxDotLength.getValue() * interline);
        final int minDots = constants.minDottedDots.getValue();
        final int minSpan = (int) Math.round(constants.minDottedSpan.getValue() * interline);
        final int x0 = Math.max(1, region.x);
        final int x1 = Math.min(width - 1, region.x + region.width);
        final int y0 = Math.max(clearance + 1, region.y);
        final int y1 = Math.min(height - clearance - 2, region.y + region.height);
        final List<int[]> lines = new ArrayList<>(); // first, last, row

        for (int r = y0; r <= y1; r++) {
            int first = -1; // Left end of current chain
            int last = -1; // Right end of last dot in chain
            int dots = 0;
            int runStart = -1;

            for (int c = x0; c <= x1; c++) {
                final boolean core = (c < x1) && (buf.get(c, r) == 0) && (buf.get(
                        c,
                        r - clearance - 1) != 0) && (buf.get(c, r + clearance + 1) != 0);

                if (core) {
                    if (runStart < 0) {
                        runStart = c;
                    }

                    continue;
                }

                if (runStart < 0) {
                    continue;
                }

                final int runEnd = c - 1;
                final int runLength = runEnd - runStart + 1;
                final boolean isDot = ((runLength <= maxDash) || ((last >= 0) && (runLength
                        <= 2 * maxDash))) && isIsolated(buf, runStart, runEnd, r, clearance);

                if (isDot && (last >= 0) && ((runStart - last - 1) <= interline)) {
                    dots++;
                    last = runEnd;
                } else {
                    if ((dots >= minDots) && ((last - first) >= minSpan)) {
                        addLine(lines, first, last, r, interline);
                    }

                    first = isDot ? runStart : -1;
                    last = isDot ? runEnd : -1;
                    dots = isDot ? 1 : 0;
                }

                runStart = -1;
            }

            if ((dots >= minDots) && ((last - first) >= minSpan)) {
                addLine(lines, first, last, r, interline);
            }
        }

        final List<Point> starts = new ArrayList<>();

        for (int[] line : lines) {
            starts.add(new Point(line[0], line[2]));
        }

        return starts;
    }

    //------------//
    // isIsolated //
    //------------//
    /**
     * Tell whether a horizontal run of ink is a dot: clear all around, within the clearance
     * above and below it, unlike a piece of a letter or of a note.
     */
    private static boolean isIsolated (ByteProcessor buf,
                                       int start,
                                       int end,
                                       int r,
                                       int clearance)
    {
        for (int y = r - clearance; y <= r + clearance; y++) {
            if ((buf.get(start - 1, y) == 0) || (buf.get(end + 1, y) == 0)) {
                return false;
            }
        }

        for (int x = start - 1; x <= end + 1; x++) {
            if ((buf.get(x, r - clearance - 1) == 0) || (buf.get(x, r + clearance + 1) == 0)) {
                return false;
            }
        }

        return true;
    }

    //---------//
    // addLine //
    //---------//
    /**
     * Add a piece of dotted line, merged with any piece of the same line found on a nearby
     * row: the line starts at the leftmost piece.
     */
    private static void addLine (List<int[]> lines,
                                 int first,
                                 int last,
                                 int r,
                                 int interline)
    {
        for (int[] line : lines) {
            if ((Math.abs(line[2] - r) <= (interline / 2)) && (first <= (line[1] + interline))
                    && (last >= (line[0] - interline))) {
                if (first < line[0]) {
                    line[0] = first;
                    line[2] = r;
                }

                line[1] = Math.max(line[1], last);

                return;
            }
        }

        lines.add(new int[]{first, last, r});
    }

    //--------------//
    // leadingPiece //
    //--------------//
    /**
     * Report the first piece of a word glyph, past an opening parenthesis, if it has the size
     * of an octave value.
     *
     * @param glyph the word glyph
     * @param value the word value
     * @param sheet the containing sheet
     * @return the registered glyph of the value, or null
     */
    private static Glyph leadingPiece (Glyph glyph,
                                       String value,
                                       Sheet sheet)
    {
        final int interline = sheet.getScale().getInterline();
        final List<Glyph> pieces = GlyphFactory.buildGlyphs(
                glyph.getRunTable(),
                glyph.getTopLeft());
        Collections.sort(pieces, Comparator.comparingInt(Glyph::getLeft));

        // A parenthesis may come in thin fragments
        final boolean paren = value.startsWith("(");
        int index = 0;

        while (paren && (index < pieces.size()) && (pieces.get(index).getWidth() < (constants
                .maxParenWidth.getValue() * interline))) {
            index++;
        }

        final Glyph first = (pieces.size() > index) ? pieces.get(index) : null;

        if ((first == null) || (first.getHeight() < (constants.minValueHeight.getValue()
                * interline)) || (first.getWidth() > (constants.maxValueWidth.getValue()
                        * interline))) {
            return null;
        }

        if (!paren) {
            return sheet.getGlyphIndex().registerOriginal(first);
        }

        // Within parentheses, the line starts after the closing one
        final int maxX = first.getLeft() + first.getWidth() + (int) Math.round(constants
                .maxParenWidth.getValue() * interline);
        final List<Glyph> parts = new ArrayList<>();

        for (Glyph piece : pieces) {
            if (piece.getLeft() <= maxX) {
                parts.add(piece);
            }
        }

        return sheet.getGlyphIndex().registerOriginal(GlyphFactory.buildGlyph(parts));
    }

    //-------------//
    // ownerSystem //
    //-------------//
    /**
     * Report the system where a sign read in a system goes: that of its staff. A sign read in
     * the gap above the next system, but owned by its first staff, goes to that next system,
     * which has not been linked yet when systems are processed one after the other.
     *
     * @param staff  the staff that owns the sign, if any
     * @param system the system where the sign was read
     * @return the target system, or null
     */
    private static SystemInfo ownerSystem (Staff staff,
                                           SystemInfo system)
    {
        if (staff == null) {
            return null;
        }

        final SystemInfo owner = staff.getSystem();

        if (owner == system) {
            return system;
        }

        if ((owner.getId() > system.getId()) && !AdvancedTopics.processSystemsInParallel()) {
            return owner;
        }

        return null;
    }

    //---------------//
    // getOwnerStaff //
    //---------------//
    /**
     * Report the staff an octave sign applies to.
     * <p>
     * Between two staves the sign most often applies to the lower one, even when printed closer
     * to the upper one: an "8va" above a staff is far more frequent than an "8vb" below a staff.
     * It applies to the upper one only when hugging it, or closer to it and reading "8vb".
     *
     * @param glyph the value glyph of the sign
     * @param sheet the containing sheet
     * @return the staff to shift
     */
    private static Staff getOwnerStaff (Glyph glyph,
                                        Sheet sheet)
    {
        final Point point = glyph.getCenter();
        final Staff closest = sheet.getStaffManager().getClosestStaff(point);
        Staff upper = null;
        Staff lower = null;
        double upperGap = Double.MAX_VALUE;
        double lowerGap = Double.MAX_VALUE;

        for (Staff staff : sheet.getStaffManager().getStaves()) {
            if ((point.x < staff.getAbscissa(HorizontalSide.LEFT))
                    || (point.x > staff.getAbscissa(HorizontalSide.RIGHT))) {
                continue;
            }

            final double above = point.y - staff.getLastLine().yAt(point.x);
            final double below = staff.getFirstLine().yAt(point.x) - point.y;

            if ((above > 0) && (above < upperGap)) {
                upper = staff;
                upperGap = above;
            }

            if ((below > 0) && (below < lowerGap)) {
                lower = staff;
                lowerGap = below;
            }
        }

        // A staff that does not span the sign, as the first one of an indented system, is no
        // candidate
        if ((upper == null) || (lower == null)) {
            return (lower != null) ? lower : ((upper != null) ? upper : closest);
        }

        if (upperGap < (constants.maxUpperStaffRatio.getValue() * lowerGap)) {
            return upper;
        }

        return ((upperGap < lowerGap) && readsBassa(glyph, sheet)) ? upper : lower;
    }

    //------------//
    // readsBassa //
    //------------//
    /**
     * Tell whether the letters that follow the value of an octave sign read "vb": beyond the
     * short "v", a tall stem rises as high as the value, which the "a" of "8va" does not.
     *
     * @param glyph the value glyph of the sign
     * @param sheet the containing sheet
     * @return true if so
     */
    private static boolean readsBassa (Glyph glyph,
                                       Sheet sheet)
    {
        final ByteProcessor buf = sheet.getPicture().getSource(Picture.SourceKey.BINARY);

        if (buf == null) {
            return false;
        }

        final Rectangle box = glyph.getBounds();
        final int interline = sheet.getScale().getInterline();
        final int xMax = Math.min(box.x + box.width + (3 * interline), buf.getWidth());
        final int yMax = Math.min(box.y + (box.height / 2), buf.getHeight());
        final int yMin = Math.max(0, box.y + (box.height / 8));

        for (int x = box.x + box.width; x < xMax; x++) {
            int ink = 0;

            for (int y = yMin; y < yMax; y++) {
                if (buf.get(x, y) == 0) {
                    ink++;
                }
            }

            if (ink >= (0.9 * (yMax - yMin))) {
                return true;
            }
        }

        return false;
    }

    //--------------//
    // isWithinText //
    //--------------//
    /**
     * Report whether the candidate value glyph is a character of a line of text rather
     * than the number of an octave sign.
     * <p>
     * An "8" is also a digit of a year in a composer's dates or of a metronome mark, and a
     * plausible reading of an italic letter. Such a glyph sits in a run of characters of
     * its own height, while a real octave number stands alone ("va" is shorter, and a
     * continuation's parentheses make a short run) and is followed by its line, dashed,
     * dotted or solid, perhaps after "va". Only a glyph showing both signs of text, a long
     * run and no line, is discarded: a real sign with a note touching it makes a long run,
     * and a sign over a single note may show hardly any line.
     *
     * @param glyph the candidate value glyph
     * @param sheet the containing sheet
     * @return true if the glyph is better read as text
     */
    private static boolean isWithinText (Glyph glyph,
                                         Sheet sheet)
    {
        final ByteProcessor buf = sheet.getPicture().getSource(Picture.SourceKey.BINARY);

        if (buf == null) {
            return false;
        }

        final Rectangle box = glyph.getBounds();

        if (box.width <= 0 || box.height <= 0) {
            return false;
        }

        if (textRun(buf, box) < constants.minTextRun.getValue() * box.width) {
            return false;
        }

        final int interline = sheet.getScale().getInterline();

        return lineShare(buf, box, interline) < constants.minLineShare.getValue();
    }

    //---------//
    // textRun //
    //---------//
    /**
     * Report the width of the run of tall ink the glyph belongs to: the columns, on either
     * side, whose ink spans most of the glyph height, with gaps no wider than between
     * characters.
     */
    private static int textRun (ByteProcessor buf,
                                Rectangle box)
    {
        final int maxGap = Math.max(2, (int) (0.6 * box.width));
        final int x1 = box.x + box.width;
        int right = x1;
        int left = box.x;

        for (int x = x1 + 1, gap = 0; gap <= maxGap && x < buf.getWidth(); x++) {
            if (isTallColumn(buf, x, box)) {
                right = x;
                gap = 0;
            } else {
                gap++;
            }
        }

        for (int x = box.x - 1, gap = 0; gap <= maxGap && x >= 0; x--) {
            if (isTallColumn(buf, x, box)) {
                left = x;
                gap = 0;
            } else {
                gap++;
            }
        }

        return right - left;
    }

    //--------------//
    // isTallColumn //
    //--------------//
    private static boolean isTallColumn (ByteProcessor buf,
                                         int x,
                                         Rectangle box)
    {
        final int y0 = Math.max(0, box.y);
        final int y1 = Math.min(buf.getHeight() - 1, box.y + box.height);
        int top = -1;
        int bottom = -1;

        for (int y = y0; y <= y1; y++) {
            if (buf.get(x, y) == 0) {
                if (top < 0) {
                    top = y;
                }

                bottom = y;
            }
        }

        return top >= 0 && (bottom - top + 1) >= 0.7 * box.height;
    }

    //-----------//
    // lineShare //
    //-----------//
    /**
     * Report the best share of a window 3 interlines long, starting at most 2.5 glyph widths
     * right of the glyph, whose columns hold ink on one row band with clear rows just above
     * and below it - that is, a thin horizontal line, dashed or not.
     */
    private static double lineShare (ByteProcessor buf,
                                     Rectangle box,
                                     int interline)
    {
        final int width = buf.getWidth();
        final int height = buf.getHeight();
        final int x1 = box.x + box.width;
        final int length = 3 * interline;
        final int clearance = Math.max(2, interline / 4);
        final int step = Math.max(1, interline / 4);
        double best = 0;

        for (int r = box.y; r <= box.y + box.height; r++) {
            if (r - clearance - 1 < 0 || r + clearance + 1 >= height) {
                continue;
            }

            for (int s = 0; s <= 2.5 * box.width; s += step) {
                final int c0 = x1 + s;

                if (c0 + length >= width) {
                    break;
                }

                int hits = 0;

                for (int c = c0; c < c0 + length; c++) {
                    final boolean core = buf.get(c, r - 1) == 0 || buf.get(c, r) == 0
                            || buf.get(c, r + 1) == 0;
                    final boolean clear = buf.get(c, r - clearance - 1) != 0
                            && buf.get(c, r - clearance) != 0
                            && buf.get(c, r + clearance) != 0
                            && buf.get(c, r + clearance + 1) != 0;

                    if (core && clear) {
                        hits++;
                    }
                }

                best = Math.max(best, (double) hits / length);
            }
        }

        return best;
    }

    //---------//
    // lineEnd //
    //---------//
    /**
     * Report the abscissa where the line of an octave sign ends: its dashes, dots or solid
     * run, on the row where a thin horizontal line follows the value, with gaps no wider
     * than between dashes or across a note that crosses it, up to its end hook if any.
     * A slur lying along or close to the line hides it for a while: columns inked on the
     * line row count as hidden line rather than as a gap, up to a limit.
     * <p>
     * On a tilted page, the row followed is tilted likewise, or nearly so: a flat row would
     * leave the dashes after a few interlines, and the notes further on would not be shifted.
     *
     * @param buf       the binary image
     * @param box       the value glyph bounds
     * @param interline the staff interline
     * @param xMax      the right end of the staff
     * @param slope     the slope of the page
     * @return the abscissa of the last line pixel, or null if no line follows the value
     */
    private static Integer lineEnd (ByteProcessor buf,
                                    Rectangle box,
                                    int interline,
                                    int xMax,
                                    double slope)
    {
        if ((buf == null) || (box.width <= 0) || (box.height <= 0)) {
            return null;
        }

        if (Math.abs(slope) < MIN_LINE_TILT) {
            return lineEndAlong(buf, box, interline, xMax, 0);
        }

        // The slope of the line may differ slightly from the global one
        Integer best = null;

        for (int i = -2; i <= 2; i++) {
            final Integer end = lineEndAlong(buf, box, interline, xMax, slope + (i * LINE_TILT_STEP));

            if ((end != null) && ((best == null) || (end > best))) {
                best = end;
            }
        }

        return best;
    }

    /**
     * Report the abscissa where the line of an octave sign ends, along rows of the provided
     * slope.
     */
    private static Integer lineEndAlong (ByteProcessor buf,
                                         Rectangle box,
                                         int interline,
                                         int xMax,
                                         double slope)
    {

        final int width = Math.min(buf.getWidth(), xMax + interline);
        final int height = buf.getHeight();
        final int clearance = Math.max(2, interline / 4);
        final int maxGap = 2 * interline;
        final int maxCovered = 6 * interline;
        final int minRun = Math.max(2, interline / 3);
        final int x1 = box.x + box.width;
        Integer best = null;

        for (int r0 = box.y; r0 <= box.y + box.height; r0++) {
            int last = -1;
            int gap = 0;
            int covered = 0; // Columns since last line pixel where ink lies on the line row
            int run = 0;
            int hook = -1; // A hook ends the line, unless the line goes on right after it
            boolean lineSeen = false; // Before any line, a tall stem is a letter, as in "8va"

            for (int c = x1; c < width && gap <= maxGap && covered <= maxCovered; c++) {
                final int r = r0 + (int) Math.rint(slope * (c - x1));

                if (r - clearance - 1 < 0 || r + clearance + 1 >= height) {
                    break;
                }

                final boolean core = buf.get(c, r - 1) == 0 || buf.get(c, r) == 0
                        || buf.get(c, r + 1) == 0;
                final boolean clear = buf.get(c, r - clearance - 1) != 0
                        && buf.get(c, r - clearance) != 0
                        && buf.get(c, r + clearance) != 0
                        && buf.get(c, r + clearance + 1) != 0;

                run = (core && clear) ? run + 1 : 0;
                lineSeen |= run >= minRun;

                if ((hook >= 0) && (c - hook > maxGap)) {
                    break; // Nothing went on: it was the end hook
                }

                if (core && clear) {
                    // Past a hook, only a dash resumes the line: a stem reaching up to the
                    // line looks like a hook
                    if ((hook < 0) || (run >= minRun)) {
                        hook = -1;
                        last = c;
                        gap = 0;
                        covered = 0;
                    }
                } else if (core && lineSeen && (hook < 0)
                        && isHook(buf, c, r, clearance, interline)) {
                    last = c;
                    hook = c;
                } else if (core && (last >= 0) && (hook < 0)) {
                    // Line ink crowded by a nearby slur, or hidden under it
                    covered++;
                    gap = 0;
                } else if (last >= 0 || c - x1 > maxGap) {
                    gap++;
                }
            }

            if ((last >= 0) && ((best == null) || (last > best))) {
                best = last;
            }
        }

        return best;
    }

    //--------//
    // isHook //
    //--------//
    /**
     * Tell whether a column holds the end hook of a line: ink from the line row down or up
     * for most of an interline, and none on the other side, unlike a stem crossing it.
     * <p>
     * A dashed hook, as LilyPond draws at the end of the 8va lines of Chopin's Black Keys
     * etude, is inked for only half of it: once its first dash goes down from the line row for
     * half of it, thin, half is enough. A thick dot of a dotted line is not thin.
     * Otherwise the line went on to a fingering just after the hook, and the note under it
     * was shifted as well.
     */
    private static boolean isHook (ByteProcessor buf,
                                   int c,
                                   int r,
                                   int clearance,
                                   int interline)
    {
        final int lg = (2 * interline) / 3;

        for (int dir : new int[]{1, -1}) {
            final int far = r + dir * lg;
            final int back = r - dir * (clearance + 1);

            if (far < 0 || far >= buf.getHeight() || back < 0 || back >= buf.getHeight()) {
                continue;
            }

            if (buf.get(c, back) == 0) {
                continue;
            }

            int ink = 0;

            for (int y = r; y != far; y += dir) {
                if (buf.get(c, y) == 0) {
                    ink++;
                }
            }

            if (ink >= 0.9 * lg) {
                return true;
            }

            // A dash of the hook starts at the line, whose row may be one off the one scanned,
            // and goes down thin, unlike a thick dot of a dotted line
            final int start = r + dir * (1 + lg / 2);
            final int side = Math.max(2, clearance / 2);

            if ((ink >= 0.5 * lg) && (start >= 0) && (start < buf.getHeight()) && (c - side >= 0)
                    && (c + side < buf.getWidth())) {
                boolean attached = true;
                boolean thin = true;

                for (int y = r + dir; y != start; y += dir) {
                    attached &= buf.get(c, y) == 0;

                    // Past the thin line, nothing on either side
                    if (Math.abs(y - r) >= 3) {
                        thin &= (buf.get(c - side, y) != 0) && (buf.get(c + side, y) != 0);
                    }
                }

                if (attached && thin) {
                    return true;
                }
            }
        }

        return false;
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Scale.Fraction minGapFromStaff = new Scale.Fraction(
                2.0,
                "Minimum vertical gap from upper or lower staff");

        private final Constant.Ratio minTextRun = new Constant.Ratio(
                2.8,
                "Run of tall ink, in value widths, from which the value may be a text character");

        private final Constant.Ratio minDashesPerInterline = new Constant.Ratio(
                0.4,
                "Minimum count of dashes per interline along the line of a lone octave value");

        private final Constant.Ratio drawnGrade = new Constant.Ratio(
                0.8,
                "Grade of an octave sign read from the PDF");

        private final Constant.Ratio maxUpperStaffRatio = new Constant.Ratio(
                0.3,
                "Ratio of gaps to the staves around a sign below which it applies to the upper one");

        private final Constant.Ratio minValueHeight = new Constant.Ratio(
                0.5,
                "Minimum height, in interlines, of an octave value read within a longer word");

        private final Constant.Ratio maxParenWidth = new Constant.Ratio(
                0.4,
                "Maximum width, in interlines, of a parenthesis around an octave value");

        private final Constant.Ratio maxValueWidth = new Constant.Ratio(
                1.5,
                "Maximum width, in interlines, of an octave value read within a longer word");

        private final Constant.Ratio minLineShare = new Constant.Ratio(
                0.6,
                "Share of a short window right of the value that its line must fill");

        private final Constant.Integer maxDottedScans = new Constant.Integer(
                "scans",
                12,
                "Maximum count of text scans left of dotted lines, per system");

        private final Constant.Integer minDottedDots = new Constant.Integer(
                "dots",
                8,
                "Minimum count of dots or dashes in a dotted line");

        private final Constant.Ratio minDottedSpan = new Constant.Ratio(
                3.0,
                "Minimum length, in interlines, of a dotted line");

        private final Constant.Ratio maxDotLength = new Constant.Ratio(
                0.6,
                "Maximum length, in interlines, of a dot or dash of a dotted line");

        private final Constant.Ratio minPunctuationRatio = new Constant.Ratio(
                0.7,
                "Minimum share of punctuation in a word read from the dots of an octave line");

        private final Constant.Ratio minDottedValueHeight = new Constant.Ratio(
                1.2,
                "Minimum height, in interlines, of an octave value before a dotted line");

        private final Constant.Ratio maxDottedValueHeight = new Constant.Ratio(
                2.5,
                "Maximum height, in interlines, of an octave value before a dotted line");

        private final Constant.Ratio maxDottedValueWidth = new Constant.Ratio(
                2.0,
                "Maximum width, in interlines, of a digit of an octave value before a dotted line");

        private final Constant.Ratio minSuffixHeight = new Constant.Ratio(
                0.7,
                "Minimum height, in interlines, of a suffix letter of an octave value (as \"va\")");

        private final Constant.Ratio maxDigitGap = new Constant.Ratio(
                0.4,
                "Maximum gap, in interlines, between the digits of an octave value");

        private final Constant.Ratio minDottedGrade = new Constant.Ratio(
                0.5,
                "Minimum grade of an octave value read left of a dotted line");
    }

    //--------//
    // Editor //
    //--------//
    /**
     * User editor for an octave shift.
     * <p>
     * A logical octave shift can span several systems, starting in one system and stopping
     * in another system.
     * <p>
     * User editing of such logical octave shift includes the ability to extend or shrink the
     * logical octave shift, which implies to work on several physical instances.
     * <p>
     * The chosen implementation for this "possibly-multi-system" editor is to work on the whole
     * vertical sequence of physical instances.
     * This sequence can dynamically grow or shrink according to user actions.
     * Note that this behavior departs from the general design of InterEditor class working on
     * a single dedicated Inter instance.
     * <p>
     * Each physical OctaveShiftInter instance has a triplet of editing handles:
     * <ul>
     * <li>{@link LeftHandle}
     * <li>{@link MiddleHandle}
     * <li>{@link RightHandle}
     * </ul>
     * The triplet always contains a middle handle.
     * But a left handle and/or a right handle can be dynamically allocated or removed, according to
     * the current position (and thus role) of the physical instance within the vertical sequence.
     */
    private static class Editor
            extends InterEditor
    {
        private final List<OctaveShiftInter> seq; // Current sequence of physical shifts

        private final List<OctaveShiftInter> originalSeq;// Original sequence of physical shifts

        private final Map<OctaveShiftInter, Model> models = new TreeMap<>(byStaffId);

        private final Map<OctaveShiftInter, Model> originalModels = new TreeMap<>(byStaffId);

        private final Map<OctaveShiftInter, Triplet> triplets = new TreeMap<>(byStaffId);

        private final Map<OctaveShiftInter, Collection<Link>> links = new TreeMap<>(byStaffId);

        private final Sheet sheet;

        private final Scale scale;

        private final StaffManager stfMgr;

        private final InterService interService;

        public Editor (OctaveShiftInter os)
        {
            super(os);

            if (os.getGlyph() != null) {
                originalGlyph = os.getGlyph();
            }

            sheet = os.getStaff().getSystem().getSheet();
            scale = sheet.getScale();
            stfMgr = sheet.getStaffManager();
            interService = (InterService) sheet.getInterIndex().getEntityService();

            seq = os.getSequence();
            originalSeq = new ArrayList<>(seq);

            // Initial handles creation
            for (OctaveShiftInter osi : seq) {
                createHandles(osi);
            }

            // Initial handle selection
            final Triplet triplet = triplets.get(os);
            selectedHandle = (triplet.right != null) ? triplet.right
                    : (triplet.left != null) ? triplet.left : triplet.middle;
        }

        /**
         * Report a perhaps modified dy value, so that OctaveShift remains vertically in the
         * gutter between its current upper and lower staves.
         *
         * @param dy the user vertical translation
         * @param os the underlying OctaveShiftInter
         * @return the adjusted dy value
         */
        private int adjustDy (int dy,
                              OctaveShiftInter os)
        {
            final Staff staff = os.getStaff();
            final Point middle = PointUtil.rounded(PointUtil.middle(os.getLine()));
            final int mx = middle.x; // Middle point abscissa
            final int targetMy = middle.y + dy; // Middle point target ordinate
            final int minYGap = scale.toPixels(constants.minGapFromStaff);
            int yGap;

            switch (os.getKind()) {
                case ALTA -> {
                    // Stay above current staff
                    yGap = (staff.getFirstLine().yAt(mx) - minYGap) - targetMy;
                    if (yGap < 0) {
                        dy += yGap;
                    } else {
                        // Stay below upper staff if any
                        final Staff upper = getLimitingStaff(stfMgr.vertNeighbors(staff, TOP), os);
                        if (upper != null) {
                            yGap = targetMy - (upper.getLastLine().yAt(mx) + minYGap);
                            if (yGap < 0) {
                                dy -= yGap;
                            }
                        } else {
                            // Stay below top of sheet
                            if (targetMy < 0) {
                                dy -= targetMy;
                            }
                        }
                    }
                }
                case BASSA -> {
                    // Stay below current staff
                    yGap = targetMy - (staff.getLastLine().yAt(mx) + minYGap);
                    if (yGap < 0) {
                        dy -= yGap;
                    } else {
                        // Stay above lower staff if any
                        final Staff lower = getLimitingStaff(
                                stfMgr.vertNeighbors(staff, BOTTOM),
                                os);
                        if (lower != null) {
                            yGap = (lower.getFirstLine().yAt(mx) - minYGap) - targetMy;
                            if (yGap < 0) {
                                dy += yGap;
                            }
                        } else {
                            // Stay above bottom of sheet
                            yGap = sheet.getPicture().getHeight() - targetMy;
                            if (yGap < 0) {
                                dy += yGap;
                            }
                        }
                    }
                }
            }

            return dy;
        }

        /**
         * Report whether the provided Inter is concerned by this editor.
         * <p>
         * For this "multi-inter" editor we consider the whole sequence of inters.
         *
         * @param inter provided inter
         * @return true if provided inter is involved in 'seq'
         */
        @Override
        public boolean concerns (Inter inter)
        {
            return seq.contains(inter);
        }

        /**
         * Create the triplet of OctaveShift handles, according to instance position within the
         * global sequence.
         *
         * @param os the OctaveShiftInter at hand
         */
        private void createHandles (OctaveShiftInter os)
        {
            final int idx = seq.indexOf(os);
            final Triplet triplet = new Triplet();
            triplets.put(os, triplet);
            models.put(os, new Model(os));
            originalModels.put(os, new Model(os));

            // Left handle on top line only
            if (idx == 0) {
                handles.add(triplet.left = new LeftHandle(os, models.get(os).p1));
            }

            // Middle handle on every line
            handles.add(triplet.middle = new MiddleHandle(os, PointUtil.middle(os.getLine())));

            // Right handle on bottom line only
            if (idx == seq.size() - 1) {
                handles.add(triplet.right = new RightHandle(os, models.get(os).p2));
            }
        }

        @Override
        protected void doit ()
        {
            for (OctaveShiftInter os : seq) {
                final Model model = models.get(os);
                os.line.setLine(model.p1, model.p2);
                os.setHookCopy(model.hookEnd);
                os.setBounds(null);
            }
        }

        /**
         * Report the staff, if any, that would represent the vertical limit for octave shift.
         *
         * @param others provided list of vertical staff neighbors, perhaps empty
         * @param os     the underlying OctaveShiftInter
         * @return the limiting staff found or null
         */
        private Staff getLimitingStaff (List<Staff> others,
                                        OctaveShiftInter os)
        {
            final Point middle = PointUtil.rounded(PointUtil.middle(os.getLine()));
            final int mx = (int) middle.getX(); // Middle point abscissa
            Staff best = null;
            int bestDx = Integer.MAX_VALUE;

            for (Staff s : others) {
                // Choose the abscissawise closest staff
                final int sLeft = s.getAbscissa(LEFT);
                final int sRight = s.getAbscissa(RIGHT);

                if ((mx >= sLeft) && (mx <= sRight)) {
                    return s;
                }

                final int dx = Math.min(Math.abs(sLeft - mx), Math.abs(sRight - mx));
                if (bestDx > dx) {
                    bestDx = dx;
                    best = s;
                }
            }

            return best;
        }

        private InterEditor getMiniEditor (OctaveShiftInter os)
        {
            return new MiniEditor(os);
        }

        /**
         * Specific handle management that does not forbid to drag beyond system limits.
         *
         * @param dx user location translation in abscissa
         * @param dy user location translation in ordinate
         */
        @Override
        protected void moveHandle (int dx,
                                   int dy)
        {
            if (dx == 0 && dy == 0) {
                return;
            }

            if (selectedHandle.move(dx, dy)) {
                hasMoved = true;
                lastPt = new Point(lastPt.x + dx, lastPt.y + dy);
                doit();
            }
        }

        @Override
        public void publish ()
        {
            if (selectedHandle != null) {
                final Inter inter = ((OsHandle) selectedHandle).os; // The current os
                tracker.setInter(inter); // This triggers the dynamic display of os links
                tracker.setSystem(inter.getStaff().getSystem());
            }
        }

        /**
         * Publish the sequence of OctaveShiftInter instances.
         */
        private void publishSequence ()
        {
            // To make tracker focus on selected OctaveShiftInter
            publish();

            // To make all OctaveShiftInter in 'seq' displayed,
            // even those not yet registered in a SIG
            SwingUtilities.invokeLater(
                    () -> interService.publish(
                            new EntityListEvent<>(
                                    this,
                                    SelectionHint.ENTITY_TRANSIENT,
                                    MouseMovement.DRAGGING,
                                    seq)));
        }

        /**
         * Remove the provided OctaveShiftInter instance, with its model and handle triplet.
         *
         * @param os the instance to remove
         */
        private void removeOctaveShift (OctaveShiftInter os)
        {
            seq.remove(os);
            models.remove(os);

            final Triplet triplet = triplets.get(os);
            triplets.remove(os);

            if (triplet.left != null) {
                handles.remove(triplet.left);
            }

            if (triplet.middle != null) {
                handles.remove(triplet.middle);
            }

            if (triplet.right != null) {
                handles.remove(triplet.right);
            }

            if (os.getSig() != null) {
                // We store links now, before os get removed from sig
                links.put(os, os.getLinks());
            }
            os.remove();
        }

        /**
         * Shrink the provided OctaveShiftInter at current abscissa.
         *
         * @param os octave shift being shrunk
         * @param x  current end abscissa
         */
        private void shrinkOctaveShift (OctaveShiftInter os,
                                        int x)
        {
            final Model model = models.get(os);
            final Triplet triplet = triplets.get(os);
            model.p2.setLocation(x, model.p2.getY());
            model.hookEnd = new Point2D.Double(x, model.p2.getY() + os.getHookLg());
            triplet.middle.getPoint().setLocation(
                    (model.p1.getX() + model.p2.getX()) / 2.0,
                    model.p2.getY());
            handles.add(triplet.right = new RightHandle(os, model.p2));

            selectedHandle = triplet.right;

            publishSequence();
        }

        @Override
        public void undo ()
        {
            for (OctaveShiftInter os : seq) {
                final Model originalModel = originalModels.get(os);
                os.line.setLine(originalModel.p1, originalModel.p2);
                os.setHookCopy(originalModel.hookEnd);
                os.setBounds(null);
                super.undo();
            }
        }

        /**
         * Update the left and right extensions for every OctaveShiftInter in 'seq'.
         *
         * @param takeAll true for including all 'seq' inters, even those flagged as REMOVED
         */
        private void updateExtensions (boolean takeAll)
        {
            final List<OctaveShiftInter> fSeq = new ArrayList<>();
            for (OctaveShiftInter os : seq) {
                if (takeAll || !os.isRemoved()) {
                    fSeq.add(os);
                }
            }

            for (OctaveShiftInter os : fSeq) {
                final int idx = fSeq.indexOf(os);

                if (idx == 0) { // first
                    os.setExtension(LEFT, null);
                    os.setExtension(RIGHT, (fSeq.size() > 1) ? fSeq.get(1) : null);
                } else if (idx < fSeq.size() - 1) { // medium
                    os.setExtension(LEFT, fSeq.get(idx - 1));
                    fSeq.get(idx - 1).setExtension(RIGHT, os);

                    os.setExtension(RIGHT, fSeq.get(idx + 1));
                    fSeq.get(idx + 1).setExtension(LEFT, os);
                } else { // last
                    os.setExtension(LEFT, fSeq.get(idx - 1));
                    os.setExtension(RIGHT, null);
                }
            }
        }

        //------------//
        // LeftHandle //
        //------------//
        /**
         * A left handle moves the whole line vertically and the left point horizontally
         * while staying within staff gutter.
         * <p>
         * It can however be dragged beyond current system to extend to previous staff or to
         * shrink with next staff.
         */
        private class LeftHandle
                extends OsHandle
        {
            public LeftHandle (OctaveShiftInter os,
                               Point2D center)
            {
                super(os, center);
            }

            @Override
            public boolean move (int dx,
                                 int dy)
            {
                final Point newPt = new Point(lastPt.x + dx, lastPt.y + dy);

                // Stay away from staff left
                final int xTarget = (int) center.getX() + dx;
                int xGap = xTarget - os.getStaff().getAbscissa(LEFT);

                if (xGap < 0) {
                    dx -= xGap;
                } else {
                    // Stay away from line right
                    if (triplet.right != null) {
                        xGap = (int) triplet.right.getPoint().getX() - xTarget;
                    } else {
                        xGap = (int) os.getLine().getX2() - xTarget;
                    }

                    if (xGap < 0) {
                        dx += xGap;
                    }
                }

                dy = adjustDy(dy, os); // Stay within current gutter

                // Data
                if (model.hookEnd != null) {
                    PointUtil.add(model.hookEnd, 0, dy);
                }

                // Handles
                PointUtil.add(model.p1, dx, dy);

                if (triplet.middle != null) {
                    PointUtil.add(triplet.middle.getPoint(), dx / 2.0, dy);
                }

                PointUtil.add(model.p2, 0, dy);

                // Look beyond current system
                final Part curPart = os.staff.getPart();
                final int curStaffIdx = os.staff.getIndexInPart();

                // Extension to previous staff?
                final Part prevPart = curPart.getPrecedingInPage();
                if (prevPart != null) {
                    final Staff prevStaff = prevPart.getStaves().get(curStaffIdx);
                    if ((prevPart != null) && prevStaff.contains(newPt)) {
                        // Left extend current octave shift to start of its staff
                        final List<AbstractChordInter> chords = os.staff.getChords();
                        final AbstractChordInter chLeft = chords.get(0);
                        model.p1.setLocation(chLeft.getCenterLeft().x, model.p2.getY());
                        triplet.middle.getPoint().setLocation(
                                (model.p1.getX() + model.p2.getX()) / 2.0,
                                model.p2.getY());
                        handles.remove(triplet.left);
                        triplet.left = null;

                        // Create a new octave shift from current abscissa to end of prevStaff
                        final List<AbstractChordInter> otherChords = prevStaff.getChords();
                        final AbstractChordInter chRight = otherChords.get(otherChords.size() - 1);
                        final OctaveShiftInter nos = new OctaveShiftInter(
                                os.shape,
                                os.kind,
                                new Line2D.Double(
                                        newPt.x,
                                        newPt.y,
                                        chRight.getCenterRight().x,
                                        newPt.y),
                                null);
                        nos.setManual(true);
                        nos.setStaff(prevStaff);
                        nos.computeValueDimensions(sheet);
                        logger.debug("Created {}", nos);
                        seq.add(0, nos);
                        createHandles(nos);
                        selectedHandle = triplets.get(nos).left;

                        publishSequence();
                    }
                }

                // Shrinking with next staff at current abscissa?
                if (seq.indexOf(os) < seq.size() - 1) {
                    final Part nextPart = curPart.getNextInPage();
                    if (nextPart != null) {
                        final Staff nextStaff = nextPart.getStaves().get(curStaffIdx);
                        if ((nextStaff != null) && nextStaff.contains(newPt)) {
                            removeOctaveShift(os);
                            shrinkOctaveShift(seq.get(0), newPt.x);
                        }
                    }
                }

                return true;
            }
        }

        //--------------//
        // MiddleHandle //
        //--------------//
        /**
         * A middle handle translates all points the same, but vertically and horizontally
         * stays within staff gutter.
         * <p>
         * It cannot be dragged beyond current system.
         */
        private class MiddleHandle
                extends OsHandle
        {
            public MiddleHandle (OctaveShiftInter os,
                                 Point2D center)
            {
                super(os, center);
            }

            @Override
            public boolean move (int dx,
                                 int dy)
            {
                if (triplet.left != null && triplet.right != null) {
                    // Stay within left and right staff sides
                    final int left = os.getStaff().getAbscissa(LEFT);
                    int xGap = (int) triplet.left.getPoint().getX() + dx - left;
                    if (xGap < 0) {
                        dx -= xGap;
                    }

                    final int right = os.getStaff().getAbscissa(RIGHT);
                    xGap = right - (int) triplet.right.getPoint().getX() + dx;
                    if (xGap < 0) {
                        dx += xGap;
                    }
                } else {
                    dx = 0; // No horizontal move
                }

                dy = adjustDy(dy, os);

                // Data
                model.translate(dx, dy);

                // Handles
                PointUtil.add(center, dx, dy);

                return true;
            }
        }

        //------------//
        // MiniEditor //
        //------------//
        /**
         * This class is a trick to fill an EditingTask focused on a specific OctaveShiftInter.
         */
        private class MiniEditor
                extends InterEditor
        {
            public MiniEditor (OctaveShiftInter os)
            {
                super(os);
            }

            @Override
            public void finalDoit ()
            {
                Editor.this.doit();
                updateExtensions(true); // Take all inters in 'seq'
            }

            @Override
            public void undo ()
            {
                Editor.this.undo();
                updateExtensions(false); // Take in 'seq' only the inters non flagged as REMOVED
            }
        }

        //----------//
        // OsHandle //
        //----------//
        /**
         * A UI handle, with its underlying OctaveShiftInter instance.
         * <p>
         * Reference to related OctaveShiftInter is needed, since this editor can handle several
         * physical OctaveShiftInter instances making a long logical octave shift on several staves.
         */
        private abstract class OsHandle
                extends Handle
        {
            protected final OctaveShiftInter os; // Underlying OS instance

            protected final Model model; // Model for OS

            protected final Triplet triplet; // Triplet of left / middle / right handles

            public OsHandle (OctaveShiftInter os,
                             Point2D center)
            {
                super(center);
                this.os = os;
                model = models.get(os);
                triplet = triplets.get(os);
            }
        }

        //-------------//
        // RightHandle //
        //-------------//
        /**
         * A right handle moves the whole line vertically and the right point horizontally
         * while staying within staff gutter.
         * <p>
         * It can however be dragged beyond current system to shrink with previous staff or to
         * extend with next staff.
         */
        private class RightHandle
                extends OsHandle
        {
            public RightHandle (OctaveShiftInter os,
                                Point2D center)
            {
                super(os, center);
            }

            @Override
            public boolean move (int dx,
                                 int dy)
            {
                final Point newPt = new Point(lastPt.x + dx, lastPt.y + dy);

                // Stay away from staff right
                final int xTarget = (int) center.getX() + dx;
                int xGap = os.getStaff().getAbscissa(RIGHT) - xTarget;

                if (xGap < 0) {
                    dx += xGap;
                } else {
                    // Stay away from line left
                    if (triplet.left != null) {
                        xGap = xTarget - (int) triplet.left.getPoint().getX();
                    } else {
                        xGap = xTarget - (int) os.getLine().getX1();
                    }

                    if (xGap < 0) {
                        dx -= xGap;
                    }
                }

                dy = adjustDy(dy, os);

                // Data
                if (model.hookEnd != null) {
                    PointUtil.add(model.hookEnd, dx, dy);
                }

                // Handles
                PointUtil.add(model.p1, 0, dy);

                if (triplet.middle != null) {
                    PointUtil.add(triplet.middle.getPoint(), dx / 2.0, dy);
                }

                PointUtil.add(model.p2, dx, dy);

                // Look beyond current system
                final Part curPart = os.staff.getPart();
                final int curStaffIdx = os.staff.getIndexInPart();

                // Shrinking with previous staff at current abscissa?
                if (seq.indexOf(os) > 0) {
                    final Part prevPart = curPart.getPrecedingInPage();
                    if (prevPart != null) {
                        final Staff prevStaff = prevPart.getStaves().get(curStaffIdx);
                        if ((prevStaff != null) && prevStaff.contains(newPt)) {
                            removeOctaveShift(os);
                            shrinkOctaveShift(seq.get(seq.size() - 1), newPt.x);
                        }
                    }
                }

                // Extension to next staff?
                final Part nextPart = curPart.getNextInPage();
                if (nextPart != null) {
                    final Staff nextStaff = nextPart.getStaves().get(curStaffIdx);
                    if ((nextStaff != null) && nextStaff.contains(newPt)) {
                        // Right extend current octave shift to end of its staff
                        final List<AbstractChordInter> chords = os.staff.getChords();
                        final AbstractChordInter chRight = chords.get(chords.size() - 1);
                        model.p2.setLocation(chRight.getCenterRight().x, model.p2.getY());
                        triplet.middle.getPoint().setLocation(
                                (model.p1.getX() + model.p2.getX()) / 2.0,
                                model.p2.getY());
                        handles.remove(triplet.right);
                        triplet.right = null;
                        model.hookEnd = null;

                        // Create a new octave shift from start of nextStaff to current abscissa
                        final List<AbstractChordInter> otherChords = nextStaff.getChords();
                        final AbstractChordInter chLeft = otherChords.get(0);
                        final OctaveShiftInter nos = new OctaveShiftInter(
                                os.shape,
                                os.kind,
                                new Line2D.Double(
                                        chLeft.getCenterLeft().x,
                                        newPt.y,
                                        newPt.x,
                                        newPt.y),
                                new Point2D.Double(newPt.x, newPt.y + os.getHookLg()));
                        nos.setManual(true);
                        nos.setStaff(nextStaff);
                        nos.computeValueDimensions(sheet);
                        logger.debug("Created {}", nos);
                        seq.add(nos);
                        createHandles(nos);
                        selectedHandle = triplets.get(nos).right;

                        publishSequence();
                    }
                }

                return true;
            }
        }

        //---------//
        // Triplet //
        //---------//
        /**
         * The 3 possible handles for editing an OctaveShiftInter.
         */
        private static class Triplet
        {
            LeftHandle left;

            MiddleHandle middle;

            RightHandle right;
        }
    }

    //------//
    // Kind //
    //------//
    public static enum Kind
    {
        ALTA, // Notes to be performed higher than written
        BASSA; // Notes to be performed lower than written
    }

    //-------//
    // Model //
    //-------//
    public static class Model
            implements ObjectUIModel
    {
        // OTTAVA, QUINDICESIMA or VENTIDUESIMA
        public Shape shape;

        // ALTA or BASSA
        public Kind kind;

        // Line left ending point (area center for the 8/15/22 symbol)
        public Point2D p1;

        // Line right ending point
        public Point2D p2;

        // (Optional) Hook ending point (above or below p2)
        public Point2D hookEnd;

        public Model (OctaveShiftInter os)
        {
            this(os.shape, os.kind, os.line.getP1(), os.line.getP2(), os.hookEnd);
        }

        public Model (Shape shape,
                      Kind kind,
                      Point2D p1,
                      Point2D p2,
                      Point2D hookEnd)
        {
            this.shape = shape;
            this.kind = kind;
            this.p1 = new Point2D.Double(p1.getX(), p1.getY());
            this.p2 = new Point2D.Double(p2.getX(), p2.getY());
            this.hookEnd = (hookEnd == null) ? null
                    : new Point2D.Double(hookEnd.getX(), hookEnd.getY());
        }

        @Override
        public void translate (double dx,
                               double dy)
        {
            PointUtil.add(p1, dx, dy);
            PointUtil.add(p2, dx, dy);

            if (hookEnd != null) {
                PointUtil.add(hookEnd, dx, dy);
            }
        }
    }
}
