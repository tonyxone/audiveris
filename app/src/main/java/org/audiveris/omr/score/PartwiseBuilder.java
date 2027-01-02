//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                  P a r t w i s e B u i l d e r                                 //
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
package org.audiveris.omr.score;

import org.audiveris.omr.WellKnowns;
import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Shape;
import static org.audiveris.omr.glyph.Shape.CODA;
import static org.audiveris.omr.glyph.Shape.SEGNO;
import org.audiveris.omr.glyph.ShapeSet.HeadMotif;
import org.audiveris.omr.math.Rational;
import org.audiveris.omr.score.DrumSet.DrumInstrument;
import org.audiveris.omr.score.DrumSet.DrumSound;
import org.audiveris.omr.score.DrumSet.MotifSign;
import static org.audiveris.omr.score.MusicXML.*;
import org.audiveris.omr.sheet.Book;
import org.audiveris.omr.sheet.Part;
import org.audiveris.omr.sheet.PartBarline;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.SheetStub;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.rhythm.Measure;
import org.audiveris.omr.sheet.rhythm.MeasureStack;
import org.audiveris.omr.sheet.rhythm.Slot;
import org.audiveris.omr.sheet.rhythm.SlotVoice;
import org.audiveris.omr.sheet.rhythm.Voice;
import org.audiveris.omr.sheet.vector.VectorChecker;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.AbstractBeamInter;
import org.audiveris.omr.sig.inter.AbstractChordInter;
import org.audiveris.omr.sig.inter.AbstractNoteInter;
import org.audiveris.omr.sig.inter.AbstractPauseInter;
import org.audiveris.omr.sig.inter.AbstractTimeInter;
import org.audiveris.omr.sig.inter.AlterInter;
import org.audiveris.omr.sig.inter.ArpeggiatoInter;
import org.audiveris.omr.sig.inter.ArticulationInter;
import org.audiveris.omr.sig.inter.BeamGroupInter;
import org.audiveris.omr.sig.inter.BeatUnitInter;
import org.audiveris.omr.sig.inter.BowInter;
import org.audiveris.omr.sig.inter.ChordNameInter;
import org.audiveris.omr.sig.inter.ClefInter;
import org.audiveris.omr.sig.inter.DynamicsInter;
import org.audiveris.omr.sig.inter.EndingInter;
import org.audiveris.omr.sig.inter.FermataInter;
import org.audiveris.omr.sig.inter.FingeringInter;
import org.audiveris.omr.sig.inter.HeadChordInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.inter.KeyInter;
import org.audiveris.omr.sig.inter.LyricItemInter;
import org.audiveris.omr.sig.inter.MarkerInter;
import org.audiveris.omr.sig.inter.MeasureRepeatInter;
import org.audiveris.omr.sig.inter.MetronomeInter;
import org.audiveris.omr.sig.inter.MultipleRestInter;
import org.audiveris.omr.sig.inter.OctaveShiftInter;
import org.audiveris.omr.sig.inter.OrnamentInter;
import org.audiveris.omr.sig.inter.PedalInter;
import org.audiveris.omr.sig.inter.PlayingInter;
import org.audiveris.omr.sig.inter.PluckingInter;
import org.audiveris.omr.sig.inter.RehearsalInter;
import org.audiveris.omr.sig.inter.RestChordInter;
import org.audiveris.omr.sig.inter.SentenceInter;
import org.audiveris.omr.sig.inter.SlurInter;
import org.audiveris.omr.sig.inter.SmallChordInter;
import org.audiveris.omr.sig.inter.StaffBarlineInter;
import org.audiveris.omr.sig.inter.TremoloInter;
import org.audiveris.omr.sig.inter.TupletInter;
import org.audiveris.omr.sig.inter.WedgeInter;
import org.audiveris.omr.sig.relation.ChordArpeggiatoRelation;
import org.audiveris.omr.sig.relation.ChordArticulationRelation;
import org.audiveris.omr.sig.relation.ChordBowRelation;
import org.audiveris.omr.sig.relation.ChordDynamicsRelation;
import org.audiveris.omr.sig.relation.ChordNameRelation;
import org.audiveris.omr.sig.relation.ChordOrnamentRelation;
import org.audiveris.omr.sig.relation.ChordPauseRelation;
import org.audiveris.omr.sig.relation.ChordPedalRelation;
import org.audiveris.omr.sig.relation.ChordSentenceRelation;
import org.audiveris.omr.sig.relation.ChordSyllableRelation;
import org.audiveris.omr.sig.relation.FermataChordRelation;
import org.audiveris.omr.sig.relation.MarkerBarRelation;
import org.audiveris.omr.sig.relation.OctaveShiftChordRelation;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.sig.relation.SlurHeadRelation;
import org.audiveris.omr.text.FontInfo;
import org.audiveris.omr.text.TextRole;
import static org.audiveris.omr.text.TextRole.*;
import org.audiveris.omr.ui.symbol.TextFont;
import org.audiveris.omr.util.HorizontalSide;
import static org.audiveris.omr.util.HorizontalSide.*;
import org.audiveris.omr.util.OmrExecutors;
import static org.audiveris.omr.util.VerticalSide.*;
import org.audiveris.proxymusic.AboveBelow;
import org.audiveris.proxymusic.Accidental;
import org.audiveris.proxymusic.Arpeggiate;
import org.audiveris.proxymusic.Articulations;
import org.audiveris.proxymusic.Attributes;
import org.audiveris.proxymusic.Backup;
import org.audiveris.proxymusic.BackwardForward;
import org.audiveris.proxymusic.BarStyleColor;
import org.audiveris.proxymusic.Barline;
import org.audiveris.proxymusic.Bass;
import org.audiveris.proxymusic.BassStep;
import org.audiveris.proxymusic.Beam;
import org.audiveris.proxymusic.BeamValue;
import org.audiveris.proxymusic.Clef;
import org.audiveris.proxymusic.ClefSign;
import org.audiveris.proxymusic.Coda;
import org.audiveris.proxymusic.Credit;
import org.audiveris.proxymusic.Defaults;
import org.audiveris.proxymusic.Degree;
import org.audiveris.proxymusic.DegreeAlter;
import org.audiveris.proxymusic.DegreeType;
import org.audiveris.proxymusic.DegreeValue;
import org.audiveris.proxymusic.Direction;
import org.audiveris.proxymusic.DirectionType;
import org.audiveris.proxymusic.Dynamics;
import org.audiveris.proxymusic.Empty;
import org.audiveris.proxymusic.EmptyPlacement;
import org.audiveris.proxymusic.EnclosureShape;
import org.audiveris.proxymusic.Encoding;
import org.audiveris.proxymusic.Ending;
import org.audiveris.proxymusic.Fermata;
import org.audiveris.proxymusic.Fingering;
import org.audiveris.proxymusic.FontStyle;
import org.audiveris.proxymusic.FontWeight;
import org.audiveris.proxymusic.FormattedText;
import org.audiveris.proxymusic.FormattedTextId;
import org.audiveris.proxymusic.Forward;
import org.audiveris.proxymusic.Grace;
import org.audiveris.proxymusic.Harmony;
import org.audiveris.proxymusic.HarmonyAlter;
import org.audiveris.proxymusic.Identification;
import org.audiveris.proxymusic.Instrument;
import org.audiveris.proxymusic.Key;
import org.audiveris.proxymusic.Kind;
import org.audiveris.proxymusic.LeftCenterRight;
import org.audiveris.proxymusic.Lyric;
import org.audiveris.proxymusic.LyricFont;
import org.audiveris.proxymusic.MarginType;
import org.audiveris.proxymusic.MeasureNumbering;
import org.audiveris.proxymusic.MeasureNumberingValue;
import org.audiveris.proxymusic.MeasureRepeat;
import org.audiveris.proxymusic.MeasureStyle;
import org.audiveris.proxymusic.Metronome;
import org.audiveris.proxymusic.MidiInstrument;
import org.audiveris.proxymusic.MultipleRest;
import org.audiveris.proxymusic.Notations;
import org.audiveris.proxymusic.Note;
import org.audiveris.proxymusic.NoteType;
import org.audiveris.proxymusic.Notehead;
import org.audiveris.proxymusic.NoteheadValue;
import org.audiveris.proxymusic.ObjectFactory;
import org.audiveris.proxymusic.OctaveShift;
import org.audiveris.proxymusic.Offset;
import org.audiveris.proxymusic.Ornaments;
import org.audiveris.proxymusic.OverUnder;
import org.audiveris.proxymusic.PageLayout;
import org.audiveris.proxymusic.PageMargins;
import org.audiveris.proxymusic.PartList;
import org.audiveris.proxymusic.PartName;
import org.audiveris.proxymusic.Pedal;
import org.audiveris.proxymusic.PedalType;
import org.audiveris.proxymusic.PerMinute;
import org.audiveris.proxymusic.Pitch;
import org.audiveris.proxymusic.PlacementText;
import org.audiveris.proxymusic.Print;
import org.audiveris.proxymusic.Repeat;
import org.audiveris.proxymusic.Rest;
import org.audiveris.proxymusic.RightLeftMiddle;
import org.audiveris.proxymusic.Root;
import org.audiveris.proxymusic.RootStep;
import org.audiveris.proxymusic.Scaling;
import org.audiveris.proxymusic.ScoreInstrument;
import org.audiveris.proxymusic.ScorePart;
import org.audiveris.proxymusic.ScorePartwise;
import org.audiveris.proxymusic.Segno;
import org.audiveris.proxymusic.Slur;
import org.audiveris.proxymusic.Sound;
import org.audiveris.proxymusic.StaffDetails;
import org.audiveris.proxymusic.StaffLayout;
import org.audiveris.proxymusic.StartStop;
import org.audiveris.proxymusic.StartStopContinue;
import org.audiveris.proxymusic.StartStopDiscontinue;
import org.audiveris.proxymusic.Stem;
import org.audiveris.proxymusic.StemValue;
import org.audiveris.proxymusic.Step;
import org.audiveris.proxymusic.Supports;
import org.audiveris.proxymusic.SystemLayout;
import org.audiveris.proxymusic.SystemMargins;
import org.audiveris.proxymusic.Technical;
import org.audiveris.proxymusic.TextElementData;
import org.audiveris.proxymusic.Tie;
import org.audiveris.proxymusic.Tied;
import org.audiveris.proxymusic.TiedType;
import org.audiveris.proxymusic.Time;
import org.audiveris.proxymusic.TimeModification;
import org.audiveris.proxymusic.TimeSymbol;
import org.audiveris.proxymusic.Tuplet;
import org.audiveris.proxymusic.TypedText;
import org.audiveris.proxymusic.Unpitched;
import org.audiveris.proxymusic.UpDownStopContinue;
import org.audiveris.proxymusic.UprightInverted;
import org.audiveris.proxymusic.Wedge;
import org.audiveris.proxymusic.WedgeType;
import org.audiveris.proxymusic.Work;
import org.audiveris.proxymusic.YesNo;
import org.audiveris.proxymusic.util.Marshalling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.JAXBException;

import java.awt.Font;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.ListIterator;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/**
 * Class <code>PartwiseBuilder</code> builds a ProxyMusic MusicXML {@link ScorePartwise}
 * from an Audiveris {@link Score} instance.
 *
 * @author Hervé Bitteur
 */
public class PartwiseBuilder
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(PartwiseBuilder.class);

    /** A future which reflects whether JAXB has been initialized. */
    private static final Future<Void> loading = OmrExecutors.getCachedLowExecutor().submit( () -> {
        try {
            Marshalling.getContext(ScorePartwise.class);
        } catch (JAXBException ex) {
            logger.warn("Error preloading JaxbContext", ex);
            throw ex;
        }

        return null;
    });

    /** Default page horizontal margin. */
    private static final BigDecimal pageHorizontalMargin = new BigDecimal(
            constants.pageHorizontalMargin.getValue());

    /** Default page vertical margin. */
    private static final BigDecimal pageVerticalMargin = new BigDecimal(
            constants.pageVerticalMargin.getValue());

    /** Maximum level number. */
    private static final int MAX_LEVEL_NUMBER = 16;

    /** Maximum number to tell apart the wedges that overlap. */
    private static final int MAX_WEDGE_NUMBER = 16;

    //~ Instance fields ----------------------------------------------------------------------------

    /** The ScorePartwise instance to be populated. */
    private final ScorePartwise scorePartwise = new ScorePartwise();

    /** The related score. */
    private final Score score;

    /** Score source. */
    private final Source source = new Source();

    /** Current context. */
    private final Current current = new Current();

    /**
     * Per logical part, across pages: the time signature last exported, and the last one
     * read on the page - to return to after a run of bars with an inferred time.
     */
    private final Map<LogicalPart, TimeRational[]> partTimes = new LinkedHashMap<>();

    /** Current flags. */
    private final IsFirst isFirst = new IsFirst();

    /** Map of OctaveShift numbers, reset for every (physical) Part. */
    private final Map<OctaveShiftInter, Integer> octaveShiftNumbers = new LinkedHashMap<>();

    /** Map of Slur numbers, reset for every LogicalPart. */
    private final Map<SlurInter, Integer> slurNumbers = new LinkedHashMap<>();

    /** Map of Tuplet numbers, reset for every Measure. */
    private final Map<TupletInter, Integer> tupletNumbers = new LinkedHashMap<>();

    /** Factory for ProxyMusic entities. */
    private final ObjectFactory factory = new ObjectFactory();

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Create a new PartwiseBuilder object, on a related score instance.
     *
     * @param score the underlying score
     * @throws InterruptedException if the thread has been interrupted
     * @throws ExecutionException   if a checked exception was thrown
     */
    private PartwiseBuilder (Score score)
            throws InterruptedException, ExecutionException
    {
        // Make sure the JAXB context is ready
        loading.get();

        this.score = score;
    }

    //~ Methods ------------------------------------------------------------------------------------

    //---------//
    // addSlur //
    //---------//
    private void addSlur (SlurInter slur,
                          Integer num,
                          HorizontalSide side,
                          boolean continuation)
    {
        final Staff staff = current.note.getStaff();
        final CubicCurve2D curve = slur.getCurve();

        // Slur element
        final Slur pmSlur = factory.createSlur();

        if (num != null) {
            pmSlur.setNumber(num);
        }

        // Type
        pmSlur.setType(
                continuation ? StartStopContinue.CONTINUE
                        : ((side == LEFT) ? StartStopContinue.START : StartStopContinue.STOP));

        // Placement
        if (side == LEFT) {
            pmSlur.setPlacement(slur.isAbove() ? AboveBelow.ABOVE : AboveBelow.BELOW);
        }

        // End point
        final Point2D end = (side == LEFT) ? curve.getP1() : curve.getP2();
        pmSlur.setDefaultX(toTenths(end.getX() - current.note.getCenterLeft().x));
        pmSlur.setDefaultY(yOf(end, staff));

        // Control point
        final Point2D ctrl = (side == LEFT) ? curve.getCtrlP1() : curve.getCtrlP2();

        if ((side == LEFT) && continuation) {
            pmSlur.setBezierX2(toTenths(ctrl.getX() - end.getX()));
            pmSlur.setBezierY2(toTenths(end.getY() - ctrl.getY()));
        } else {
            pmSlur.setBezierX(toTenths(ctrl.getX() - end.getX()));
            pmSlur.setBezierY(toTenths(end.getY() - ctrl.getY()));
        }

        getNotations().getTiedOrSlurOrTuplet().add(pmSlur);
    }

    //-----------//
    // buildClef //
    //-----------//
    private Clef buildClef (ClefInter clef)
    {
        Clef pmClef = factory.createClef();

        // Staff number (only for multi-staff parts)
        if (current.logicalPart.isMultiStaff()) {
            pmClef.setNumber(new BigInteger("" + (1 + clef.getStaff().getIndexInPart())));
        }

        Shape shape = clef.getShape();

        if (shape != Shape.PERCUSSION_CLEF) {
            /**
             * MusicXML specifications for clef 'line' element.
             * Line numbers are counted from the bottom of the staff.
             * Standard values are:
             * 2 for the G sign (treble clef),
             * 4 for the F sign (bass clef),
             * 3 for the C sign (alto clef) and
             * 5 for TAB (on a 6-line staff).
             * <p>
             * We could add:
             * 4 for the C sign (tenor clef)
             */
            pmClef.setLine(new BigInteger("" + (3 - (int) Math.rint(clef.getPitch() / 2.0))));
        }

        switch (shape) {
            case G_CLEF, G_CLEF_SMALL -> pmClef.setSign(ClefSign.G);

            case G_CLEF_8VA -> {
                pmClef.setSign(ClefSign.G);
                pmClef.setClefOctaveChange(new BigInteger("1"));
            }

            case G_CLEF_8VB -> {
                pmClef.setSign(ClefSign.G);
                pmClef.setClefOctaveChange(new BigInteger("-1"));
            }

            case C_CLEF -> pmClef.setSign(ClefSign.C);

            case F_CLEF, F_CLEF_SMALL -> pmClef.setSign(ClefSign.F);

            case F_CLEF_8VA -> {
                pmClef.setSign(ClefSign.F);
                pmClef.setClefOctaveChange(new BigInteger("1"));
            }
            case F_CLEF_8VB -> {
                pmClef.setSign(ClefSign.F);
                pmClef.setClefOctaveChange(new BigInteger("-1"));
            }

            case PERCUSSION_CLEF -> pmClef.setSign(ClefSign.PERCUSSION);

            default -> logger.error("Clef shape not exported {}", shape);
        }

        return pmClef;
    }

    //------------------//
    // checkOctaveShift //
    //------------------//
    /**
     * Check for insertion of start or stop of an octave-shift element.
     *
     * @param chord the chord at hand
     * @param side  LEFT for octaveShift start check, RIGHT for octaveShift stop check
     */
    private void checkOctaveShift (AbstractChordInter chord,
                                   HorizontalSide side)
    {
        try {
            // Exclude chords not in SIG, such as fake chords
            if (chord.getId() == 0)
                return;

            final SIGraph sig = current.system.getSig();
            final Set<Relation> rels = sig.getRelations(chord, OctaveShiftChordRelation.class);

            for (Relation rel : rels) {
                final OctaveShiftChordRelation oscRel = (OctaveShiftChordRelation) rel;
                final OctaveShiftInter os = (OctaveShiftInter) sig.getOppositeInter(chord, rel);

                if (oscRel.getSide() != side) {
                    // A line over a single chord links it on the LEFT only: the SIG keeps
                    // one OctaveShiftChordRelation per pair, so the RIGHT one is dropped.
                    // Its stop belongs after that same chord, or the shift never ends.
                    final boolean loneChord = side == RIGHT && oscRel.getSide() == LEFT
                            && os.getChordRelation(RIGHT) == null;

                    if (!loneChord) {
                        continue;
                    }
                }

                // Insert octave-shift element?
                OctaveShift octaveShift = null;
                if (side == RIGHT) {
                    if (os.getExtension(RIGHT) == null) {
                        octaveShift = factory.createOctaveShift();
                        octaveShift.setType(UpDownStopContinue.STOP);
                    }
                } else {
                    if (os.getExtension(LEFT) == null) {
                        octaveShift = factory.createOctaveShift();
                        if (os.getKind() == OctaveShiftInter.Kind.ALTA) {
                            octaveShift.setType(UpDownStopContinue.DOWN);
                        } else {
                            octaveShift.setType(UpDownStopContinue.UP); // BASSA
                        }
                    } else {
                        // TODO: uncomment the following 2 lines when Finale software can handle the CONTINUE type
                        //                        octaveShift = factory.createOctaveShift();
                        //                        octaveShift.setType(UpDownStopContinue.CONTINUE);
                    }
                }

                if (octaveShift != null) {
                    octaveShift.setNumber(getOctaveShiftNumber(os));
                    octaveShift.setSize(new BigInteger("" + os.getValue()));
                    octaveShift.setDefaultY(
                            yOf(
                                    side == LEFT ? os.getLine().getP1() : os.getLine().getP2(),
                                    os.getStaff()));

                    // Within a direction-type element
                    final DirectionType directionType = factory.createDirectionType();
                    directionType.setOctaveShift(octaveShift);

                    // Within a direction element
                    final Direction direction = factory.createDirection();
                    insertStaffId(direction, os.getStaff());

                    // NOTA: We consider ALTA is always above staff and BASSA always below
                    direction.setPlacement(
                            os.getKind() == OctaveShiftInter.Kind.ALTA ? AboveBelow.ABOVE
                                    : AboveBelow.BELOW);
                    direction.getDirectionType().add(directionType);
                    current.pmMeasure.getNoteOrBackupOrForward().add(direction);
                }
            }
        } catch (Exception ex) {
            logger.warn("Error checking octave-shift {} side on {}", side, chord, ex);
        }
    }

    //-----------------//
    // createScorePart //
    //-----------------//
    /**
     * Allocate a Proxymusic {@link ScorePart} instance that corresponds to the
     * provided Audiveris {@link LogicalPart} instance.
     *
     * @param logicalPart provided score LogicalPart
     * @return the properly initialized ScorePart instance
     */
    private ScorePartwise.Part createScorePart (LogicalPart logicalPart)
    {
        logger.debug("Creating ScorePartwise.Part for {}", logicalPart);

        // Scorepart in partList
        ScorePart pmScorePart = factory.createScorePart();
        pmScorePart.setId(logicalPart.getPid());

        PartName partName = factory.createPartName();
        pmScorePart.setPartName(partName);
        partName.setValue(
                (logicalPart.getName() != null) ? logicalPart.getName()
                        : logicalPart.getDefaultName());
        PartName partAbbrev = factory.createPartName();
        pmScorePart.setPartAbbreviation(partAbbrev);
        partAbbrev.setValue(
                (logicalPart.getAbbreviation() != null) ? logicalPart.getAbbreviation()
                        : partName.getValue());

        // Is this a drum part?
        boolean isDrumLogicalPart = false;
        final List<SheetStub> scoreStubs = score.getStubs();
        outermost:
        for (SheetStub stub : scoreStubs) {
            final Integer sheetPageId = score.getSheetPageId(stub.getNumber());
            final Sheet sheet = stub.getSheet();
            final Page page = sheet.getPages().get(sheetPageId - 1);
            for (SystemInfo system : page.getSystems()) {
                Part systemPart = system.getPartById(logicalPart.getId());
                if (systemPart != null) {
                    // we've found a SystemPart that corresponds to this LogicalPart
                    isDrumLogicalPart = systemPart.isDrumPart();
                    break outermost;
                }
            }
        }
        if (isDrumLogicalPart) {
            // If so, retrieve drumset and export all midi instruments in xml preamble.
            final DrumSet drumSet = DrumSet.getInstance();
            final Map<Integer, ScoreInstrument> instrumentMap = new LinkedHashMap<>();
            for (DrumSound sound : DrumSound.values()) {
                // Score instrument
                ScoreInstrument scoreInstrument = new ScoreInstrument();
                pmScorePart.getScoreInstrument().add(scoreInstrument);
                scoreInstrument.setId(pmScorePart.getId() + "-I" + sound.getMidi());
                scoreInstrument.setInstrumentName(sound.name());

                instrumentMap.put(sound.getMidi(), scoreInstrument);

                // Midi instrument
                MidiInstrument midiInstrument = factory.createMidiInstrument();
                pmScorePart.getMidiDeviceAndMidiInstrument().add(midiInstrument);
                midiInstrument.setId(scoreInstrument);
                midiInstrument.setMidiChannel(10); // in [1..16] range
                midiInstrument.setMidiProgram(1);
                midiInstrument.setMidiUnpitched(sound.getMidi());
                midiInstrument.setVolume(new BigDecimal(score.getVolume()));
            }
            current.instrumentMap = instrumentMap;
        } else {
            // Score instrument
            Integer midiProgram = logicalPart.getMidiProgram();

            if (midiProgram == null) {
                midiProgram = logicalPart.getDefaultProgram();
            }

            ScoreInstrument scoreInstrument = new ScoreInstrument();
            pmScorePart.getScoreInstrument().add(scoreInstrument);
            scoreInstrument.setId(pmScorePart.getId() + "-I1");
            scoreInstrument.setInstrumentName(MidiAbstractions.getProgramName(midiProgram));

            // Midi instrument
            MidiInstrument midiInstrument = factory.createMidiInstrument();
            pmScorePart.getMidiDeviceAndMidiInstrument().add(midiInstrument);
            midiInstrument.setId(scoreInstrument);
            midiInstrument.setMidiChannel(1 + ((logicalPart.getId() - 1) % 16)); // in [1..16] range
            midiInstrument.setMidiProgram(midiProgram);
            midiInstrument.setVolume(new BigDecimal(score.getVolume()));

        }

        // LogicalPart in scorePartwise
        ScorePartwise.Part pmPart = factory.createScorePartwisePart();
        scorePartwise.getPart().add(pmPart);
        pmPart.setId(pmScorePart);

        return pmPart;
    }

    //------------------//
    // getArticulations //
    //------------------//
    /**
     * Report (after creating it if necessary) the articulations elements in the
     * notations element of the current note.
     *
     * @return the note notations articulations element
     */
    private Articulations getArticulations ()
    {
        for (Object obj : getNotations().getTiedOrSlurOrTuplet()) {
            if (obj instanceof Articulations articulations) {
                return articulations;
            }
        }

        // Need to allocate articulations
        Articulations articulations = factory.createArticulations();
        getNotations().getTiedOrSlurOrTuplet().add(articulations);

        return articulations;
    }

    //---------------//
    // getAttributes //
    //---------------//
    /**
     * Report (after creating it if necessary) the measure attributes element.
     *
     * @return the measure attributes element
     */
    private Attributes getAttributes ()
    {
        final List<Object> items = current.pmMeasure.getNoteOrBackupOrForward();

        // Attributes set within a voice go where they take effect: past the notes, forwards or
        // backups written since the current attributes element, as a mid-measure clef change
        if ((current.pmAttributes != null) && items.subList(
                items.indexOf(current.pmAttributes) + 1,
                items.size()).stream().anyMatch(
                        item -> (item instanceof Note) || (item instanceof Forward)
                                || (item instanceof Backup))) {
            current.pmAttributes = null;
        }

        if (current.pmAttributes == null) {
            current.pmAttributes = new Attributes();
            items.add(current.pmAttributes);
        }

        return current.pmAttributes;
    }

    //------------------//
    // getBarlineOnLeft //
    //------------------//
    /**
     * Report the barline located on left side of the provided measure.
     *
     * @param measure the provided measure
     * @return the partBarline or null
     */
    private PartBarline getBarlineOnLeft (Measure measure)
    {
        if (measure.getLeftPartBarline() != null) {
            return measure.getLeftPartBarline();
        } else if (isFirst.measure) {
            return measure.getPart().getLeftPartBarline();
        } else {
            final Measure prevMeasure = measure.getPrecedingInSystem();

            if (prevMeasure != null) {
                if (!prevMeasure.isDummy()) {
                    return prevMeasure.getRightPartBarline();
                }
            }
        }

        return null;
    }

    //---------------//
    // getCurrentKey //
    //---------------//
    /**
     * Report the key that applies to the current part.
     * <p>
     * NOTA: This method is currently not used, should we keep it just in case?
     *
     * @return the current key
     */
    private Key getCurrentKey ()
    {
        // Browse the current list of measures backwards within current part
        List<ScorePartwise.Part.Measure> measures = current.pmPart.getMeasure();

        for (ListIterator<ScorePartwise.Part.Measure> it = measures.listIterator(
                measures.size()); it.hasPrevious();) {
            ScorePartwise.Part.Measure pmMeasure = it.previous();

            for (Object obj : pmMeasure.getNoteOrBackupOrForward()) {
                if (obj instanceof Attributes attributes) {
                    List<Key> keys = attributes.getKey();

                    if (!keys.isEmpty()) {
                        return keys.get(keys.size() - 1);
                    }
                }
            }
        }

        return null; // No key found
    }

    //--------------//
    // getNotations //
    //--------------//
    /**
     * Report (after creating it if necessary) the notations element of the current note.
     *
     * @return the note notations element
     */
    private Notations getNotations ()
    {
        // Notations allocated?
        if (current.pmNotations == null) {
            current.pmNotations = factory.createNotations();
            current.pmNote.getNotations().add(current.pmNotations);
        }

        return current.pmNotations;
    }

    //----------------//
    // getOctaveShift //
    //----------------//
    /**
     * Report the numerical octave shift, if any, for the provided note.
     *
     * @param note the provided note
     * @return the effective octave shift found: 0, +/-1, +/-2 or +/-3
     */
    private int getOctaveShift (AbstractNoteInter note)
    {
        final Staff staff = note.getStaff();
        final Point center = note.getChord().getCenter();

        // Every octave line of the system counts, not only the ones started so far: the
        // voices of a measure are written one after the other, and the first chord of a line
        // may belong to a voice written after the notes under it.
        if (note.getSig() == null) {
            return 0;
        }

        for (Inter inter : note.getSig().inters(OctaveShiftInter.class)) {
            final OctaveShiftInter os = (OctaveShiftInter) inter;

            if (os.getStaff() == staff) {
                final AbstractChordInter first = os.getChord(LEFT);
                if (first == null) {
                    continue;
                }

                final AbstractChordInter last = os.getChord(RIGHT);
                if (last == null) {
                    continue;
                }

                if (center.x >= first.getCenter().x && center.x <= last.getCenter().x) {
                    return os.getShift();
                }
            }
        }

        return 0;
    }

    //----------------------//
    // getOctaveShiftNumber //
    //----------------------//
    private Integer getOctaveShiftNumber (OctaveShiftInter os)
    {
        final Integer num = octaveShiftNumbers.get(os);

        if (num != null) {
            octaveShiftNumbers.remove(os);
            logger.debug("{} last use {} -> {}", os, num, octaveShiftNumbers);

            return num;
        } else {
            // Determine first available number
            for (int i = 1; i <= MAX_LEVEL_NUMBER; i++) {
                if (!octaveShiftNumbers.containsValue(i)) {
                    octaveShiftNumbers.put(os, i);
                    logger.debug("{} first use {} -> {}", os, i, octaveShiftNumbers);

                    return i;
                }
            }
        }

        logger.warn("No number for {}", os);

        return null;
    }

    //--------------//
    // getOrnaments //
    //--------------//
    /**
     * Report (after creating it if necessary) the ornaments elements in the notations
     * element of the current note.
     *
     * @return the note notations ornaments element
     */
    private Ornaments getOrnaments ()
    {
        for (Object obj : getNotations().getTiedOrSlurOrTuplet()) {
            if (obj instanceof Ornaments ornaments) {
                return ornaments;
            }
        }

        // Need to allocate ornaments
        Ornaments ornaments = factory.createOrnaments();
        getNotations().getTiedOrSlurOrTuplet().add(ornaments);

        return ornaments;
    }

    //--------------//
    // getTechnical //
    //--------------//
    /**
     * Report (after creating it if necessary) the technical element in the notations
     * element of the current note.
     *
     * @return the note notations technical element
     */
    private Technical getTechnical ()
    {
        for (Object obj : getNotations().getTiedOrSlurOrTuplet()) {
            if (obj instanceof Technical technical) {
                return technical;
            }
        }

        // Need to allocate technical
        Technical technical = factory.createTechnical();
        getNotations().getTiedOrSlurOrTuplet().add(technical);

        return technical;
    }

    //---------------//
    // getSlurNumber //
    //---------------//
    private Integer getSlurNumber (SlurInter slur)
    {
        Integer num = slurNumbers.get(slur);

        if (num != null) {
            slurNumbers.remove(slur);
            logger.debug("{} last use {} -> {}", slur, num, slurNumbers);

            return num;
        } else {
            // Determine first available number
            for (int i = 1; i <= MAX_LEVEL_NUMBER; i++) {
                if (!slurNumbers.containsValue(i)) {
                    if (slur.getExtension(RIGHT) != null) {
                        slurNumbers.put(slur.getExtension(RIGHT), i);
                    } else {
                        slurNumbers.put(slur, i);
                    }

                    logger.debug("{} first use {} -> {}", slur, i, slurNumbers);

                    return i;
                }
            }
        }

        logger.warn("No number for {}", slur);

        return null;
    }

    //---------//
    // getWork // No longer used
    //---------//
    private Work getWork ()
    {
        if (current.pmWork == null) {
            current.pmWork = factory.createWork();
            scorePartwise.setWork(current.pmWork);
        }

        return current.pmWork;
    }

    //--------------//
    // insertBackup //
    //--------------//
    private void insertBackup (Rational delta)
    {
        try {
            Backup backup = factory.createBackup();
            backup.setDuration(new BigDecimal(current.page.simpleDurationOf(delta)));
            current.pmMeasure.getNoteOrBackupOrForward().add(backup);
        } catch (Exception ex) {
            if (current.page.getDurationDivisor() != null) {
                logger.warn(
                        "Not able to insert backup {} at {} in {}",
                        delta,
                        current.measure,
                        current.page,
                        ex);
            }
        }
    }

    //---------------//
    // insertForward //
    //---------------//
    private void insertForward (Rational delta,
                                AbstractChordInter chord)
    {
        try {
            Forward forward = factory.createForward();
            forward.setDuration(new BigDecimal(current.page.simpleDurationOf(delta)));
            forward.setVoice("" + current.voice.getId());
            current.pmMeasure.getNoteOrBackupOrForward().add(forward);

            // Staff? (only if more than one staff in logicalPart)
            insertStaffId(forward, chord.getTopStaff());
        } catch (Exception ex) {
            if (current.page.getDurationDivisor() != null) {
                logger.warn(
                        "Not able to insert forward {} for {} at {} in {}",
                        delta,
                        chord,
                        current.measure,
                        current.page,
                        ex);
            }
        }
    }

    //--------------------//
    // insertMultipleRest //
    //--------------------//
    /**
     * Complete current measure and insert other dummy measures for this multiple measure rest
     *
     * @param stack the containing stack
     */
    private void insertMultipleRest (MeasureStack stack)
    {
        Integer count = stack.getMultipleMeasureCount(current.multipleRests);

        if (count != null) {
            if (count == 0) {
                count = constants.multirestDefaultValue.getValue();
                logger.warn(
                        "{} Multirest with no measure count, using default value {}",
                        current.measure,
                        count);
            }

            // Measure duration
            final AbstractTimeInter timeSig = stack.getCurrentTimeSignature();
            final int dur = current.page.simpleDurationOf(
                    timeSig != null ? timeSig.getTimeRational().getValue() : Rational.ONE); // Safer

            // Create as many measures as needed
            for (int num = 0; num < count; num++) {
                if (num == 0) {
                    // Multiple rest indication is only for first measure
                    final MultipleRest multipleRest = factory.createMultipleRest();
                    multipleRest.setValue(new BigInteger("" + count));

                    final MeasureStyle measureStyle = factory.createMeasureStyle();
                    measureStyle.setMultipleRest(multipleRest);

                    getAttributes().getMeasureStyle().add(measureStyle);
                }

                // Non printed measure rest for every measure
                current.pmNote = factory.createNote();
                current.pmNote.setPrintObject(YesNo.NO);

                final Rest rest = factory.createRest();
                rest.setMeasure(YesNo.YES);
                current.pmNote.setRest(rest);

                current.pmNote.setDuration(new BigDecimal(dur));

                // TODO: Is voice needed?
                //
                current.pmMeasure.getNoteOrBackupOrForward().add(current.pmNote);

                if (num != count - 1) {
                    // Insert dummy measure
                    current.pmMeasure = factory.createScorePartwisePartMeasure();
                    current.pmPart.getMeasure().add(current.pmMeasure);
                    current.pmMeasure.setNumber(
                            stack.getScoreId(current.pageMeasureIdOffset + num + 1));
                }
            }
        }
    }

    //---------------//
    // insertStaffId //
    //---------------//
    /**
     * If needed (if current logicalPart contains more than one staff),
     * we insert the id of the staff related to the element at hand.
     *
     * @param obj the element at hand
     * @staff the related score staff
     */
    @SuppressWarnings("unchecked")
    private void insertStaffId (Object obj,
                                Staff staff)
    {
        if (current.logicalPart.isMultiStaff()) {
            Class<?> classe = obj.getClass();

            try {
                Method method = classe.getMethod("setStaff", BigInteger.class);
                method.invoke(obj, new BigInteger("" + (1 + staff.getIndexInPart())));
            } catch (IllegalAccessException | IllegalArgumentException | NoSuchMethodException
                    | SecurityException | InvocationTargetException ex) {
                ex.printStackTrace();
                logger.error("Could not setStaff for element {}", classe);
            }
        }
    }

    //-----------//
    // isNewClef //
    //-----------//
    /**
     * Make sure we have a NEW clef, not already assigned in proper staff.
     * We simply look in previous measures within current part data.
     *
     * @param newClef the potentially new clef
     * @return true if this clef is really new
     */
    private boolean isNewClef (Clef newClef)
    {
        // Browse the  current list of measures backwards
        List<ScorePartwise.Part.Measure> measures = current.pmPart.getMeasure();

        for (ListIterator<ScorePartwise.Part.Measure> mit = measures.listIterator(
                measures.size()); mit.hasPrevious();) {
            ScorePartwise.Part.Measure pmMeasure = mit.previous();

            // Look backwards in measure items, checking staff
            List<Object> items = pmMeasure.getNoteOrBackupOrForward();

            for (ListIterator<Object> it = items.listIterator(items.size()); it.hasPrevious();) {
                Object obj = it.previous();

                if (obj instanceof Attributes attributes) {
                    // Check for clef on proper staff, the last one first: one attributes element
                    // may hold the clef of the staff and a change right after it, as the treble
                    // clef and the bass clef starting Chopin's first Ballade. Compared with the
                    // first, the later change back to treble was taken for no change, and dropped
                    final List<Clef> clefs = attributes.getClef();

                    for (ListIterator<Clef> cit = clefs.listIterator(clefs.size()); cit
                            .hasPrevious();) {
                        final Clef clef = cit.previous();

                        // Check proper staff (in case of multi-staff part)
                        if (Objects.equals(clef.getNumber(), newClef.getNumber())) {
                            // Same staff, so check whether the clef is the same
                            return !areEqual(clef, newClef);
                        }
                    }
                }
            }
        }

        return true; // Since no previous clef was found for the same staff
    }

    //- All processing Methods ---------------------------------------------------------------------
    //-------------------//
    // processArpeggiato //
    //-------------------//
    /**
     * Try to process an arpeggiato item.
     *
     * @param arpeggiate perhaps null
     */
    private void processArpeggiato (ArpeggiatoInter arpeggiate)
    {
        if (arpeggiate == null) {
            return;
        }

        try {
            logger.debug("Visiting {}", arpeggiate);

            Arpeggiate pmArpeggiate = factory.createArpeggiate();

            // relative-x
            pmArpeggiate.setRelativeX(
                    toTenths(arpeggiate.getCenter().x - current.note.getCenterLeft().x));

            // number ???
            // TODO
            //
            getNotations().getTiedOrSlurOrTuplet().add(pmArpeggiate);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", arpeggiate, current.page, ex);
        }
    }

    //---------------------//
    // processArticulation //
    //---------------------//
    private void processArticulation (ArticulationInter articulation)
    {
        try {
            logger.debug("Visiting {}", articulation);

            JAXBElement<?> element = getArticulationObject(articulation.getShape());

            // Staff?
            Staff staff = current.note.getStaff();

            // Placement
            Class<?> classe = element.getDeclaredType();

            Method method = classe.getMethod("setPlacement", AboveBelow.class);
            method.invoke(
                    element.getValue(),
                    (articulation.getCenter().y < current.note.getCenter().y) ? AboveBelow.ABOVE
                            : AboveBelow.BELOW);

            // Default-Y
            method = classe.getMethod("setDefaultY", BigDecimal.class);
            method.invoke(element.getValue(), yOf(articulation.getCenter(), staff));

            // Include in Articulations
            getArticulations().getAccentOrStrongAccentOrStaccato().add(element);
        } catch (IllegalAccessException | IllegalArgumentException | NoSuchMethodException
                | SecurityException | InvocationTargetException ex) {
            logger.warn("Error visiting " + articulation, ex);
        }
    }

    //--------------//
    // hasNumberOne //
    //--------------//
    /**
     * Tell whether the exported ending number includes 1 (as in "1" or "1,2").
     *
     * @param number exported ending number, perhaps null
     * @return true if 1 is one of the numbers
     */
    private static boolean hasNumberOne (String number)
    {
        if (number == null) {
            return false;
        }

        for (String num : number.split(",")) {
            if (num.equals("1")) {
                return true;
            }
        }

        return false;
    }

    //---------------//
    // isFirstEnding //
    //---------------//
    /**
     * Tell whether the provided ending, starting in current measure, is the first ending of
     * its repeat: no ending stops just before it and a backward repeat closes it.
     *
     * @param ending the ending starting at current measure
     * @return true if first ending
     */
    private boolean isFirstEnding (EndingInter ending)
    {
        if (ending.getLeftLeg() == null) {
            return false; // Continuation of an ending from the previous line
        }

        final Measure prevMeasure = current.measure.getPrecedingInScore();

        if (prevMeasure != null) {
            final PartBarline prevBar = prevMeasure.getRightPartBarline();

            if ((prevBar != null) && (prevBar.getEnding(RIGHT) != null)) {
                return false;
            }
        }

        // The ending must stop on a backward repeat
        final List<Measure> measures = current.measure.getPart().getMeasures();

        for (Measure m : measures.subList(measures.indexOf(current.measure), measures.size())) {
            final PartBarline bar = m.getRightPartBarline();

            if ((bar != null) && (bar.getEnding(RIGHT) == ending)) {
                return m.getStack().isRepeat(RIGHT);
            }
        }

        return false;
    }

    //----------------//
    // processBarline //
    //----------------//
    /**
     * Process a part barline for the current measure.
     * <p>
     * This can be a left, mid or right barline WRT the current measure.
     * <p>
     * Related entities: repeat, ending, fermata, segno, coda.
     *
     * @param partBarline the PartBarline to process
     * @param location    barline location WRT current measure
     */
    private void processBarline (PartBarline partBarline,
                                 RightLeftMiddle location)
    {
        try {
            if (partBarline == null) {
                return;
            }

            final MeasureStack stack = current.measure.getStack();
            final PartBarline.Style style = partBarline.getStyle();
            final List<FermataInter> fermatas = partBarline.getFermatas(); // Top down list
            final EndingInter ending = partBarline.getEnding(
                    (location == RightLeftMiddle.RIGHT) ? RIGHT : LEFT);
            final String endingValue = (ending != null) ? ending.getValue() : null;
            String endingNumber = (ending != null) ? ending.getExportedNumber() : null;

            if ((endingNumber != null) && !endingNumber.matches(".*[0-9].*")) {
                endingNumber = null; // No digit read, to be inferred
            }

            if (endingNumber == null && ending != null) {
                // Try to infer an endingNumber
                boolean isFirstNumber = true;
                final Measure prevMeasure = current.measure.getPrecedingInPage();
                String continuedNumber = null;
                if (prevMeasure != null) {
                    final PartBarline prevBar = prevMeasure.getRightPartBarline();
                    final EndingInter prevEnding = (prevBar != null) ? prevBar.getEnding(RIGHT)
                            : null;
                    if (prevEnding != null) {
                        // An ending with no left leg continues the one ending the previous line
                        if ((ending.getLeftLeg() == null)
                                && (prevMeasure.getStack().getSystem() != stack.getSystem())) {
                            continuedNumber = prevEnding.getExportedNumber();
                        }

                        isFirstNumber = false;
                    }
                }

                ending.setNumber(endingNumber = (continuedNumber != null) ? continuedNumber
                        : (isFirstNumber ? "1" : "2"));
            }

            if ((ending != null) && (location == RightLeftMiddle.LEFT)
                    && !hasNumberOne(endingNumber) && isFirstEnding(ending)) {
                // A first ending is played on the first pass, whatever the number read says
                logger.info("{} first ending number \"{}\" read as \"1\"",
                        current.measure, endingNumber);
                ending.setNumber(endingNumber = "1");
            }

            // Is export of barline element really needed? MusicXML says that if we just have a
            // regular barline on right side of measure, and nothing else, answer is no.
            boolean needed = false;

            // Specific barline on left side:
            needed |= (partBarline == current.measure.getLeftPartBarline());
            // On left side, with stuff (left repeat, left ending):
            needed |= ((location == RightLeftMiddle.LEFT) && (stack.isRepeat(LEFT)
                    || (ending != null)));
            // Specific barline on middle location:
            needed |= (location == RightLeftMiddle.MIDDLE);
            // On right side, but with stuff (right repeat, right ending, fermata) or non regular:
            // @formatter:off
            needed |= (location == RightLeftMiddle.RIGHT)
                              && (stack.isRepeat(RIGHT)
                                          || (ending != null)
                                          || !fermatas.isEmpty()
                                          || (style != null && style != PartBarline.Style.REGULAR));
            // @formatter:on

            if (needed) {
                try {
                    logger.debug("Visiting {} on {}", partBarline, location);

                    final Barline pmBarline = factory.createBarline();
                    pmBarline.setLocation(
                            (location == RightLeftMiddle.RIGHT) ? RightLeftMiddle.RIGHT
                                    : RightLeftMiddle.LEFT);

                    if (style != null) {
                        BarStyleColor barStyleColor = factory.createBarStyleColor();
                        barStyleColor.setValue(barStyleOf(style, location));
                        pmBarline.setBarStyle(barStyleColor);
                    }

                    switch (location) {
                        case LEFT, MIDDLE -> {
                            // (Left) repeat?
                            if (stack.isRepeat(LEFT)) {
                                Repeat repeat = factory.createRepeat();
                                repeat.setDirection(BackwardForward.FORWARD);
                                pmBarline.setRepeat(repeat);
                            }

                            // (Left side of) Ending?
                            if (ending != null) {
                                Ending pmEnding = factory.createEnding();
                                Point2D pt = ending.getLine().getP1();

                                Staff staff = current.measure.getPart().getFirstStaff();
                                pmEnding.setDefaultY(yOf(pt, staff));

                                Line2D leg = ending.getLeftLeg();
                                if (leg != null) {
                                    pmEnding.setEndLength(toTenths(leg.getY2() - pt.getY()));
                                }

                                pmEnding.setType(StartStopDiscontinue.START);

                                // Number (mandatory)
                                pmEnding.setNumber(endingNumber);

                                // Value (optional)
                                if (endingValue != null) {
                                    pmEnding.setValue(endingValue);
                                }

                                pmBarline.setEnding(pmEnding);
                            }
                        }

                        case RIGHT -> {
                            // (Right) repeat?
                            if (stack.isRepeat(RIGHT)) {
                                Repeat repeat = factory.createRepeat();
                                repeat.setDirection(BackwardForward.BACKWARD);
                                pmBarline.setRepeat(repeat);
                            }

                            // Fermata(s)?
                            if (!fermatas.isEmpty()) {
                                // Pick up first upright fermata if any
                                for (FermataInter f : fermatas) {
                                    if (f.getShape() == Shape.FERMATA) {
                                        processFermata(f, pmBarline);
                                    }

                                    break;
                                }

                                // Pick up last inverted fermata if any.
                                for (ListIterator<FermataInter> it = fermatas.listIterator(
                                        fermatas.size()); it.hasPrevious();) {
                                    FermataInter f = it.previous();

                                    if (f.getShape() == Shape.FERMATA_BELOW) {
                                        processFermata(f, pmBarline);
                                    }

                                    break;
                                }
                            }

                            // (Right side of) Ending?
                            if (ending != null) {
                                Ending pmEnding = factory.createEnding();
                                Point2D pt = ending.getLine().getP2();

                                Staff staff = current.measure.getPart().getFirstStaff();
                                pmEnding.setDefaultY(yOf(pt, staff));

                                Line2D leg = ending.getRightLeg();

                                if (leg != null) {
                                    pmEnding.setEndLength(toTenths(leg.getY2() - pt.getY()));
                                    pmEnding.setType(StartStopDiscontinue.STOP);
                                } else {
                                    pmEnding.setType(StartStopDiscontinue.DISCONTINUE);
                                }

                                // Number (mandatory)
                                pmEnding.setNumber(endingNumber);

                                pmBarline.setEnding(pmEnding);
                            }
                        }
                    }

                    // Everything is now OK
                    current.pmMeasure.getNoteOrBackupOrForward().add(pmBarline);
                } catch (Exception ex) {
                    logger.warn("Cannot process barline {} in {}", partBarline, current.page, ex);
                }
            }

            // Markers(Coda,Segno)? (TODO: add daCapo & dalSegno?)
            if (location != RightLeftMiddle.RIGHT) {
                // Check staffBarline of top staff of top part in current stack
                Part part = current.measure.getPart();
                Measure topMeasure = current.measure.getStack().getFirstMeasure();
                PartBarline topPartBarline = getBarlineOnLeft(topMeasure);

                if (topPartBarline != null) {
                    StaffBarlineInter topBarline = topPartBarline.getStaffBarline(
                            part,
                            part.getFirstStaff());

                    for (Inter marker : topBarline.getRelatedInters(MarkerBarRelation.class)) {
                        processMarker((MarkerInter) marker);
                    }
                }
            }
        } catch (Exception ex) {
            logger.warn(
                    "Error visiting {} in {} {} location:{}",
                    partBarline,
                    current.page,
                    current.measure,
                    location,
                    ex);
        }
    }

    //------------//
    // processBow //
    //------------//
    private void processBow (BowInter bow)
    {
        final EmptyPlacement placement = factory.createEmptyPlacement();
        placement.setPlacement(AboveBelow.ABOVE);

        getTechnical().getUpBowOrDownBowOrHarmonic().add(
                (bow.getShape() == Shape.BOW_DOWN) //
                        ? factory.createTechnicalDownBow(placement)
                        : factory.createTechnicalUpBow(placement));
    }

    //---------------------//
    // exportsOrphanGraces //
    //---------------------//
    /**
     * Report whether small chords linked to no standard chord are exported as grace notes.
     *
     * @return true if so
     */
    public static boolean exportsOrphanGraces ()
    {
        return constants.exportOrphanGraces.isSet();
    }

    //-----------------//
    // getOrphanGraces //
    //-----------------//
    /**
     * Gather the small chords of a measure which are neither in a voice nor linked as
     * grace to a standard chord (typically the many small notes of a cadenza).
     * <p>
     * Each of them is assigned to the next standard chord on the right (preferably in the same
     * staff), so that it can be exported as a grace note before this chord, rather than be lost.
     * Small chords with no standard chord on their right are mapped to the null key.
     * <p>
     * Unless {@link #exportsOrphanGraces} is set, only the small chords a vector PDF draws are
     * exported: on a scan most of them are noise.
     *
     * @param measure the measure to process
     * @return the map: standard chord &rarr; preceding orphan small chords (in abscissa order)
     */
    private static Map<AbstractChordInter, List<SmallChordInter>> getOrphanGraces (Measure measure)
    {
        final Map<AbstractChordInter, List<SmallChordInter>> map = new LinkedHashMap<>();
        final boolean all = exportsOrphanGraces();
        final Set<AbstractChordInter> linked = new LinkedHashSet<>();
        final List<AbstractChordInter> targets = new ArrayList<>();

        for (AbstractChordInter chord : measure.getStandardChords()) {
            if ((chord.getVoice() == null) || (chord.getTimeOffset() == null)) {
                continue;
            }

            targets.add(chord);

            if (chord instanceof HeadChordInter headChord) {
                final SmallChordInter small = headChord.getGraceChord();

                if (small != null) {
                    final BeamGroupInter group = small.getBeamGroup();
                    linked.addAll((group != null) ? group.getChords() : List.of(small));
                }
            }
        }

        final List<SmallChordInter> orphans = new ArrayList<>();

        for (HeadChordInter chord : measure.getHeadChords()) {
            if ((chord instanceof SmallChordInter small) && (small.getVoice() == null)
                    && !linked.contains(small) && (all || isDrawn(small) || isBeamedGrace(small))) {
                orphans.add(small);
            }
        }

        Collections.sort(orphans, Inters.byCenterAbscissa);

        for (SmallChordInter small : orphans) {
            final double x = small.getCenter().x;
            AbstractChordInter best = null; // Next chord on right, in same staff
            AbstractChordInter other = null; // Next chord on right, in any staff

            for (AbstractChordInter target : targets) {
                final double tx = target.getCenter().x;

                if (tx > x) {
                    if ((target.getTopStaff() == small.getTopStaff())
                            && ((best == null) || (tx < best.getCenter().x))) {
                        best = target;
                    }

                    if ((other == null) || (tx < other.getCenter().x)) {
                        other = target;
                    }
                }
            }

            // Lacking any chord on right, they will be appended at the end of the measure
            final AbstractChordInter key = (best != null) ? best : other;
            map.computeIfAbsent(key, k -> new ArrayList<>()).add(small);
        }

        return map;
    }

    //--------------------//
    // exportsSmallChords //
    //--------------------//
    /**
     * Tell whether a measure holds small chords that would get exported, even without any
     * standard chord, as in a measure made only of a cadenza.
     *
     * @param measure the measure to check
     * @return true if so
     */
    public static boolean exportsSmallChords (Measure measure)
    {
        final boolean all = exportsOrphanGraces();

        for (HeadChordInter chord : measure.getHeadChords()) {
            if (all || ((chord instanceof SmallChordInter) && isDrawn(chord))) {
                return true;
            }
        }

        return false;
    }

    //---------------//
    // isBeamedGrace //
    //---------------//
    /**
     * Tell whether a small chord is beamed with other small chords only, each on a stem: such a
     * group of graces (a run into the next chord, Mozart's Rondo alla Turca bar 26 on a scan) is
     * no noise, though no slur or stem links it to a standard chord.
     * <p>
     * A standard chord of poor heads only does not break the group: on a scan, a small head
     * merged with the accidental that touches it may be read as a poor void head (Chopin's
     * Ballade 1 bar 33, a run of 18 small notes).
     */
    private static boolean isBeamedGrace (SmallChordInter small)
    {
        final BeamGroupInter group = small.getBeamGroup();

        if (group == null) {
            return false;
        }

        int smallCount = 0;

        for (AbstractChordInter chord : group.getChords()) {
            if (chord.getStem() == null) {
                return false;
            }

            if (chord instanceof SmallChordInter) {
                smallCount++;
            } else if (!isPoor(chord)) {
                return false;
            }
        }

        return smallCount >= 2;
    }

    //--------//
    // isPoor //
    //--------//
    /**
     * Tell whether all heads of a chord are poor.
     */
    private static boolean isPoor (AbstractChordInter chord)
    {
        final List<? extends Inter> notes = chord.getNotes();
        final double maxGrade = constants.maxPoorHeadGrade.getValue();

        return !notes.isEmpty() && notes.stream().allMatch(
                n -> (n instanceof HeadInter) && (n.getGrade() < maxGrade));
    }

    //---------//
    // isDrawn //
    //---------//
    /**
     * Tell whether a vector PDF draws some head of a chord where it was recognized: a false or
     * misplaced head must not cost the real ones of its chord.
     */
    private static boolean isDrawn (AbstractChordInter chord)
    {
        final List<? extends Inter> notes = chord.getNotes();

        return notes.stream().anyMatch(VectorChecker::isDrawn);
    }

    //----------------//
    // processOrphans //
    //----------------//
    /**
     * Export small chords that belong to no standard chord as grace notes.
     * <p>
     * A run of them is a cadenza, which takes time of its own: left to steal from the next
     * note, it would pass in a flash. Its first grace note tells how long it lasts.
     *
     * @param orphans the small chords, in abscissa order
     */
    private void processOrphans (List<SmallChordInter> orphans)
    {
        if (orphans.size() >= constants.minCadenzaChords.getValue()) {
            final double quarters = orphans.size() * constants.cadenzaChordQuarters.getValue();
            current.graceMakeTime = BigDecimal.valueOf(
                    quarters * current.page.simpleDurationOf(Rational.QUARTER));
        }

        for (SmallChordInter small : orphans) {
            processChord(small);
        }

        current.graceMakeTime = null;
    }

    //--------------//
    // processChord //
    //--------------//
    private void processChord (AbstractChordInter chord)
    {
        checkOctaveShift(chord, LEFT); // Check for octave shift start

        for (Inter inter : chord.getNotes()) {
            processNote((AbstractNoteInter) inter);
        }

        checkOctaveShift(chord, RIGHT); // Check for octave shift stop
    }

    //------------------//
    // processChordName //
    //------------------//
    private void processChordName (ChordNameInter chordName)
    {
        if (chordName == null) {
            return;
        }

        try {
            logger.debug("Visiting {}", chordName);

            Point2D location = chordName.getLocation();
            Staff staff = current.note.getStaff();
            Harmony harmony = factory.createHarmony();

            // default-y
            harmony.setDefaultY(yOf(location, staff));

            // font-size
            harmony.setFontSize("" + (chordName.getFontInfo().pointSize * TextFont.TO_POINT));

            // relative-x
            harmony.setRelativeX(toTenths(location.getX() - current.note.getCenterLeft().x));

            // Placement
            harmony.setPlacement(
                    (location.getY() < current.note.getCenter().y) ? AboveBelow.ABOVE
                            : AboveBelow.BELOW);

            // Staff
            insertStaffId(harmony, staff);

            // Root
            Root root = factory.createRoot();
            RootStep rootStep = factory.createRootStep();
            rootStep.setValue(stepOf(chordName.getRoot().step));
            root.setRootStep(rootStep);

            if (chordName.getRoot().alter != 0) {
                HarmonyAlter alter = factory.createHarmonyAlter();
                alter.setValue(new BigDecimal(chordName.getRoot().alter));
                root.setRootAlter(alter);
            }

            harmony.getHarmonyChord().add(root);

            // ChordKind
            Kind kind = factory.createKind();
            kind.setValue(kindOf(chordName.getKind().type));
            kind.setText(chordName.getKind().text);

            if (chordName.getKind().parentheses) {
                kind.setParenthesesDegrees(YesNo.YES);
            }

            if (chordName.getKind().symbol) {
                kind.setUseSymbols(YesNo.YES);
            }

            harmony.getHarmonyChord().add(kind);

            // Bass
            if (chordName.getBass() != null) {
                Bass bass = factory.createBass();
                BassStep bassStep = factory.createBassStep();
                bassStep.setValue(stepOf(chordName.getBass().step));
                bass.setBassStep(bassStep);

                if (chordName.getBass().alter != 0) {
                    HarmonyAlter bassAlter = factory.createHarmonyAlter();
                    bassAlter.setValue(new BigDecimal(chordName.getBass().alter));
                    bass.setBassAlter(bassAlter);
                }

                harmony.getHarmonyChord().add(bass);
            }

            // Degrees?
            if (chordName.getDegrees() != null) {
                for (ChordNameInter.ChordDegree deg : chordName.getDegrees()) {
                    Degree degree = factory.createDegree();

                    DegreeValue value = factory.createDegreeValue();
                    value.setValue(new BigInteger("" + deg.value));
                    degree.setDegreeValue(value);

                    DegreeAlter alter = factory.createDegreeAlter();
                    alter.setValue(new BigDecimal(deg.alter));
                    degree.setDegreeAlter(alter);

                    DegreeType type = factory.createDegreeType();
                    type.setValue(typeOf(deg.type));
                    degree.setDegreeType(type);

                    harmony.getHarmonyChord().add(degree);
                }
            }

            // Everything is now OK
            current.pmMeasure.getNoteOrBackupOrForward().add(harmony);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", chordName, current.page, ex);
        }
    }

    //-------------//
    // processClef //
    //-------------//
    private void processClef (ClefInter clef)
    {
        try {
            logger.debug("Visiting {}", clef);

            Clef pmClef = buildClef(clef);

            if (isNewClef(pmClef)) {
                getAttributes().getClef().add(pmClef);
            }
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", clef, current.page, ex);
        }
    }

    //------------------//
    // processDirection //
    //------------------//
    // For sentences linked to a note
    private void processDirection (SentenceInter sentence)
    {
        try {
            logger.debug("Visiting {}", sentence);

            final String content = sentence.getValue();
            final Direction direction = factory.createDirection();
            final Point2D location = sentence.getLocation();

            DirectionType directionType = factory.createDirectionType();
            direction.getDirectionType().add(directionType);

            // Staff
            final Staff staff = current.note.getStaff();
            insertStaffId(direction, staff);

            // Placement
            direction.setPlacement(
                    (location.getY() < current.note.getCenter().y) ? AboveBelow.ABOVE
                            : AboveBelow.BELOW);
            // Metronome?
            if (sentence instanceof MetronomeInter metro) {
                final Metronome metronome = factory.createMetronome();

                // Tempo text indication?
                final String tempoText = metro.getTempoText();
                if (!tempoText.isBlank()) {
                    // NOTA: Tempo text is put in a separate directionType element
                    final FormattedTextId pmWords = factory.createFormattedTextId();
                    pmWords.setValue(tempoText);
                    pmWords.setDefaultY(yOf(location, staff));
                    pmWords.setRelativeX(
                            toTenths(location.getX() - current.note.getCenterLeft().x));
                    setFontInfo(pmWords, sentence);
                    directionType.getWordsOrSymbol().add(pmWords);

                    directionType = factory.createDirectionType();
                    direction.getDirectionType().add(directionType);
                } else {
                    metronome.setDefaultY(yOf(location, staff));
                    metronome.setRelativeX(
                            toTenths(location.getX() - current.note.getCenterLeft().x));
                }

                // Note symbol
                final BeatUnitInter.Note note = metro.getNote();
                metronome.setBeatUnit(note.toMusicXml());

                // Dotted symbol?
                if (note.hasDot()) {
                    metronome.getBeatUnitDot().add(factory.createEmpty());
                }

                // BPM text
                final PerMinute perMinute = factory.createPerMinute();
                perMinute.setValue(metro.getBpmText());
                metronome.setPerMinute(perMinute);

                if (metro.hasParentheses()) {
                    metronome.setParentheses(YesNo.YES);
                }

                directionType.setMetronome(metronome);

                // Sound tempo based on metronome value
                final Sound sound = factory.createSound();
                sound.setTempo(new BigDecimal(metro.getQuartersPerMinute()));
                direction.setSound(sound);
            } else {
                final FormattedTextId pmWords = factory.createFormattedTextId();
                pmWords.setValue(content);

                // default-y
                pmWords.setDefaultY(yOf(location, staff));

                // relative-x
                pmWords.setRelativeX(toTenths(location.getX() - current.note.getCenterLeft().x));

                // Font information
                setFontInfo(pmWords, sentence);

                directionType.getWordsOrSymbol().add(pmWords);

                // A da capo or a fine written as words tells the playing where to go
                if (TextRole.isDaCapo(content) || TextRole.isFine(content)) {
                    final Sound sound = factory.createSound();

                    if (TextRole.isDaCapo(content)) {
                        sound.setDacapo(YesNo.YES);
                    } else {
                        sound.setFine("yes");
                    }

                    direction.setSound(sound);
                }
            }

            // Everything is now OK
            current.pmMeasure.getNoteOrBackupOrForward().add(direction);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", sentence, current.page, ex);
        }
    }

    //-----------------//
    // processDynamics //
    //-----------------//
    private void processDynamics (DynamicsInter dynamics)
    {
        try {
            logger.debug("Visiting {}", dynamics);

            // No point to export incorrect dynamics
            if (dynamics.getShape() == null) {
                return;
            }

            Direction direction = factory.createDirection();
            DirectionType directionType = factory.createDirectionType();
            Dynamics pmDynamics = factory.createDynamics();

            // Precise dynamic signature
            pmDynamics.getPOrPpOrPpp().add(getDynamicsObject(dynamics.getShape()));

            // Staff?
            Staff staff = current.note.getStaff();
            insertStaffId(direction, staff);

            // Placement
            final Point location = dynamics.getCenterLeft();

            if (location.y < current.note.getCenter().y) {
                direction.setPlacement(AboveBelow.ABOVE);
            } else {
                direction.setPlacement(AboveBelow.BELOW);
            }

            // default-y
            pmDynamics.setDefaultY(yOf(location, staff));

            // Relative-x (No offset for the time being) using note left side
            pmDynamics.setRelativeX(toTenths(location.x - current.note.getCenterLeft().x));

            // Related sound level, if available
            Integer soundLevel = dynamics.getSoundLevel();

            if (soundLevel != null) {
                Sound sound = factory.createSound();
                sound.setDynamics(new BigDecimal(soundLevel));
                direction.setSound(sound);
            }

            // Everything is now OK
            directionType.getDynamics().add(pmDynamics);
            direction.getDirectionType().add(directionType);
            current.pmMeasure.getNoteOrBackupOrForward().add(direction);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", dynamics, current.page, ex);
        }
    }

    //----------------//
    // processFermata //
    //----------------//
    /**
     * Process a fermata via a note or via a barline.
     *
     * @param fermata   the fermata inter
     * @param pmBarline ProxyMusic barline when via barline, null when via note
     */
    private void processFermata (FermataInter fermata,
                                 Barline pmBarline)
    {
        try {
            logger.debug("Visiting {}", fermata);

            Fermata pmFermata = factory.createFermata();

            // default-y (of the fermata dot)
            // For upright we use bottom of the box, for inverted the top of the box
            Rectangle box = fermata.getBounds();
            Point dot;

            if (fermata.getShape() == Shape.FERMATA_BELOW) {
                dot = new Point(box.x + (box.width / 2), box.y);
            } else {
                dot = new Point(box.x + (box.width / 2), box.y + box.height);
            }

            if (current.note != null) {
                pmFermata.setDefaultY(yOf(dot, current.note.getStaff()));
            }

            // Type
            pmFermata.setType(
                    (fermata.getShape() == Shape.FERMATA) ? UprightInverted.UPRIGHT
                            : UprightInverted.INVERTED);

            // Everything is now OK
            if (pmBarline != null) {
                pmBarline.getFermata().add(pmFermata); // Add to barline
            } else {
                getNotations().getTiedOrSlurOrTuplet().add(pmFermata); // Add to note
            }
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", fermata, current.page, ex);
        }
    }

    //------------//
    // processKey //
    //------------//
    /**
     * Process a key signature, either for just one staff or globally for the whole part.
     *
     * @param keySignature the key event
     * @param global       true for whole part, false for staff indication
     */
    private void processKey (KeyInter keySignature,
                             boolean global)
    {
        try {
            logger.debug("Visiting {}", keySignature);

            if (keySignature == null) {
                return;
            }

            Integer fifths = keySignature.getFifths();

            if (fifths == null) {
                if (!keySignature.isCancel()) {
                    return;
                }

                fifths = 0; // A key cancellation goes back to no sharp nor flat
            }

            final Key key = factory.createKey();
            key.setFifths(new BigInteger("" + fifths));

            if (global) {
                // Is this new?
                final int staffCount = current.measure.getPart().getStaves().size();
                boolean isNew = false;

                for (int index = 0; index < staffCount; index++) {
                    Key currentKey = current.keys.get(index);

                    if ((currentKey == null) || !areEqual(currentKey, key)) {
                        isNew = true;

                        break;
                    }
                }

                if (isNew) {
                    getAttributes().getKey().add(key);

                    for (int index = 0; index < staffCount; index++) {
                        current.keys.put(index, key);
                    }
                }
            } else {
                final int staffIndex = keySignature.getStaff().getIndexInPart();
                final Key currentKey = current.keys.get(staffIndex);

                if ((currentKey == null) || !areEqual(currentKey, key)) {
                    key.setNumber(new BigInteger("" + (1 + staffIndex)));
                    getAttributes().getKey().add(key);
                    current.keys.put(staffIndex, key);
                }
            }
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", keySignature, current.page, ex);
        }
    }

    //-------------//
    // processKeys //
    //-------------//
    /**
     * Process the potential key signatures of the current measure.
     * We may have no key at all, or different keys from one staff to the other.
     * If all keys are the same, only one info is written.
     */
    private void processKeys ()
    {
        // Something to process?
        if (current.measure.hasKeys()) {
            // Check if all keys are the same across all staves in measure
            if (current.measure.hasSameKeys()) {
                processKey(current.measure.getKey(0), true); // global: true
            } else {
                // Work staff by staff
                final int staffCount = current.measure.getPart().getStaves().size();

                for (int index = 0; index < staffCount; index++) {
                    KeyInter key = current.measure.getKey(index);
                    processKey(key, false); // global: false
                }
            }
        } else {
            // No key signature in measure: this is meaningful only at beginning of staff
            if (isFirst.measure) {
                processKeyVoid();
            }
        }
    }

    //----------------//
    // processKeyVoid //
    //----------------//
    /**
     * Process a lack of key signature at system start.
     */
    private void processKeyVoid ()
    {
        try {
            logger.debug("processKeyVoid");

            final Key key = factory.createKey();
            key.setFifths(new BigInteger("0"));

            // Is this new?
            final int staffCount = current.measure.getPart().getStaves().size();
            boolean isNew = false;

            for (int index = 0; index < staffCount; index++) {
                Key currentKey = current.keys.get(index);

                if ((currentKey != null) && !areEqual(currentKey, key)) {
                    isNew = true;

                    break;
                }
            }

            if (isNew) {
                getAttributes().getKey().add(key);

                for (int index = 0; index < staffCount; index++) {
                    current.keys.put(index, key);
                }
            }
        } catch (Exception ex) {
            logger.warn("Error in processKeyVoid in {}", current.page, ex);
        }
    }

    //--------------------//
    // processLogicalPart //
    //--------------------//
    private void processLogicalPart (LogicalPart logicalPart,
                                     ScorePartwise.Part pmPart)
    {
        logger.debug("Processing {} for {}", logicalPart, current.page.getSheet());

        current.logicalPart = logicalPart;
        current.pmPart = pmPart;
        current.openWedges.clear();
        current.keys.clear();

        // Delegate to children the filling of measures
        logger.debug("Populating {}", logicalPart);
        isFirst.system = true;

        // Reset numbers
        slurNumbers.clear();

        // Process all systems in page
        for (SystemInfo system : current.page.getSystems()) {
            processSystem(system);
        }
    }

    //---------------//
    // processMarker //
    //---------------//
    private void processMarker (MarkerInter marker)
    {
        if (marker == null) {
            return;
        }

        try {
            logger.debug("Visiting {}", marker);

            String measureId = current.measure.getStack().getScoreId(current.pageMeasureIdOffset);
            Direction direction = factory.createDirection();
            DirectionType directionType = factory.createDirectionType();
            direction.getDirectionType().add(directionType);

            // Staff? We use top staff of current measure, perhaps not the marker staff.
            insertStaffId(direction, current.measure.getPart().getFirstStaff());

            //            // default-x
            //            empty.setDefaultX(
            //                    toTenths(marker.getCenterLeft().x - current.measure.getAbscissa(LEFT, staff)));
            //
            //            // default-y
            //            empty.setDefaultY(yOf(marker.getCenterLeft(), staff));
            //
            // Need also a Sound element
            Sound sound = factory.createSound();
            direction.setSound(sound);
            sound.setDivisions(new BigDecimal(current.page.simpleDurationOf(Rational.QUARTER)));

            switch (marker.getShape()) {
                case CODA -> {
                    sound.setCoda(measureId);
                    Coda coda = factory.createCoda();
                    directionType.getCoda().add(coda);
                }

                case SEGNO -> {
                    sound.setSegno(measureId);
                    Segno segno = factory.createSegno();
                    directionType.getSegno().add(segno);
                }

                case DA_CAPO -> {
                    FormattedText text = new FormattedText();
                    text.setValue("D.C.");
                    directionType.getWordsOrSymbol().add(text);
                    sound.setDacapo(YesNo.YES);
                }

                case DAL_SEGNO -> {
                    // Example:
                    //  <direction placement="above">
                    //	<direction-type>
                    //	    <words font-style="italic">D.S. al Fine</words>
                    //	</direction-type>
                    //	<sound dalsegno="9"/>
                    //  </direction>
                    FormattedText text = new FormattedText();
                    text.setValue("D.S.");
                    directionType.getWordsOrSymbol().add(text);

                    //TODO: we need to point back to id of measure where segno is located
                    ///sound.setDalsegno(measureId); // NO, not this measure, but the target measure!
                }

                default -> {
                    logger.warn("Unknown marker shape: {}", marker.getShape());
                    return;
                }
            }

            // Everything is now OK
            current.pmMeasure.getNoteOrBackupOrForward().add(direction);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", marker, current.page, ex);
        }
    }

    //----------------//
    // processMeasure //
    //----------------//
    private void processMeasure (Measure measure)
    {
        try {
            logger.debug("Processing {} {}", measure, current.repeatCopying ? "Copying" : "");

            // Very first measure in score?
            final boolean isPageFirstMeasure = isFirst.system && isFirst.measure;
            final boolean isScoreFirstMeasure = isFirst.page && isPageFirstMeasure;
            final MeasureStack stack = measure.getStack();

            logger.debug("{} : {}", measure, isFirst);

            current.measure = measure;
            tupletNumbers.clear();

            // Measure repeat signs in measure staves?
            final Set<MeasureRepeatInter> repeats = measure.getMeasureRepeats();

            if (!current.repeatCopying) {
                // Allocate proxymusic Measure
                current.pmMeasure = factory.createScorePartwisePartMeasure();
                current.pmPart.getMeasure().add(current.pmMeasure);
                current.pmMeasure.setNumber(stack.getScoreId(current.pageMeasureIdOffset));

                if (current.repeatStarted && repeats.isEmpty()) {
                    // Stop the repeat sequence
                    final MeasureStyle measureStyle = factory.createMeasureStyle();
                    final MeasureRepeat repeat = factory.createMeasureRepeat();
                    repeat.setType(StartStop.STOP);
                    measureStyle.setMeasureRepeat(repeat);
                    getAttributes().getMeasureStyle().add(measureStyle);

                    current.repeatStarted = false;
                }

                if (!measure.isDummy()) {
                    current.pmMeasure.setWidth(toTenths(measure.getWidth()));
                }

                if (stack.isImplicit()) {
                    current.pmMeasure.setImplicit(YesNo.YES);
                }

                // Print?
                new MeasurePrint(measure).process();

                // Left/mid barline?
                PartBarline mid = measure.getMidPartBarline();

                if (mid != null) {
                    processBarline(mid, RightLeftMiddle.MIDDLE);
                } else {
                    processBarline(getBarlineOnLeft(measure), RightLeftMiddle.LEFT);
                }

                // Divisions?
                if (isPageFirstMeasure) {
                    try {
                        getAttributes().setDivisions(
                                new BigDecimal(current.page.simpleDurationOf(Rational.QUARTER)));
                    } catch (Exception ex) {
                        if (current.page.getDurationDivisor() == null) {
                            logger.warn(
                                    "Not able to infer division value for part {} in {}",
                                    current.logicalPart.getPid(),
                                    current.page);
                        } else {
                            logger.warn("Error on divisions in {}", current.page, ex);
                        }
                    }
                }

                // Number of staves, if > 1
                if (isScoreFirstMeasure && current.logicalPart.isMultiStaff()) {
                    getAttributes().setStaves(
                            new BigInteger("" + current.logicalPart.getStaffCount()));
                }

                // Insert KeySignature(s), if any (they may vary between staves)
                processKeys();

                // Insert TimeSignature, if any
                final TimeRational[] times = partTimes.computeIfAbsent(
                        current.logicalPart,
                        p -> new TimeRational[2]);
                final AbstractTimeInter timeSig = measure.getTimeSignature();

                if (timeSig != null) {
                    processTime(timeSig);
                    times[0] = times[1] = timeSig.getTimeRational();
                } else {
                    // A time inferred from the bars (see PageRhythm), or back to the one read
                    final TimeRational wanted = (stack.getInferredTime() != null) ? stack
                            .getInferredTime() : times[1];

                    if ((wanted != null) && !wanted.equals(times[0])) {
                        processTime(wanted.num, wanted.den, null);
                        times[0] = wanted;
                    }
                }
            }

            // Clefs may be inserted further down the measure
            final ClefIterators clefIters = new ClefIterators(measure);

            // Wedges are collected and sorted for the whole measure
            final WedgeIterators wedgeIters = new WedgeIterators(measure);

            // Insert clefs that occur before the first time slot
            final List<Slot> slots = stack.getSlots();

            if (slots.isEmpty()) {
                clefIters.push(null, null);
                wedgeIters.push(Rational.ZERO);
            } else {
                clefIters.push(slots.get(0).getXOffset(), null);
                wedgeIters.push(Rational.ZERO);
            }

            // Rehearsal mark?
            for (RehearsalInter rehearsal : measure.getRehearsals()) {
                processRehearsal(rehearsal);
            }

            // Small chords not linked to any standard chord, to be exported as graces
            final Map<AbstractChordInter, List<SmallChordInter>> orphanGraces = getOrphanGraces(
                    measure);

            // Now voice per voice
            Rational timeCounter = Rational.ZERO;

            for (Voice voice : measure.getVoices()) {
                current.voice = voice;

                // Need a backup?
                if (!timeCounter.equals(Rational.ZERO)) {
                    insertBackup(timeCounter);
                    timeCounter = Rational.ZERO;
                }

                if (voice.isMeasureRest()) {
                    // Delegate to the chord children directly
                    AbstractChordInter chord = voice.getWholeChord();
                    clefIters.push(measure.getWidth(), chord.getTopStaff());
                    wedgeIters.push(chord.getTimeOffset());

                    // Unlinked small chords (e.g. a cadenza) left of the rest, drawn in the
                    // middle of the measure, as in the cadenza of Liszt's third Liebestraum
                    final List<SmallChordInter> orphans = orphanGraces.get(chord);

                    if (orphans != null) {
                        processOrphans(orphans);
                    }

                    processChord(chord);

                    if (stack.getActualDuration() != null) {
                        timeCounter = stack.getActualDuration();
                    }
                } else {
                    for (Slot slot : stack.getSlots()) {
                        SlotVoice info = voice.getSlotInfo(slot);

                        if ((info != null) && // Skip free slots
                                (info.status == SlotVoice.ChordStatus.BEGIN)) {
                            AbstractChordInter chord = info.chord;

                            // Need a forward before this chord?
                            Rational timeOffset = chord.getTimeOffset();

                            if (timeCounter.compareTo(timeOffset) < 0) {
                                insertForward(timeOffset.minus(timeCounter), chord);
                                timeCounter = timeOffset;
                            }

                            // A clef change goes at the time of the chord it stands before, past the
                            // forward: written before it, it took effect at the voice's previous
                            // time, as at the start of a bar for a voice entering after a beat, and
                            // the notes of the other voice before the change were read in it
                            clefIters.push(slot.getXOffset(), chord.getTopStaff());

                            // Wedge events occurring at this time offset?
                            wedgeIters.push(timeOffset);

                            // Unlinked small chords (e.g. a cadenza) before this chord?
                            final List<SmallChordInter> orphans = orphanGraces.get(chord);

                            if (orphans != null) {
                                processOrphans(orphans);
                            }

                            // Grace chord(s) before this chord?
                            if (chord instanceof HeadChordInter headChord) {
                                SmallChordInter small = headChord.getGraceChord();

                                if (small != null) {
                                    BeamGroupInter group = small.getBeamGroup();

                                    if (group != null) {
                                        for (AbstractChordInter ch : group.getChords()) {
                                            processChord(ch);
                                        }
                                    } else {
                                        processChord(small);
                                    }
                                }
                            }

                            // Delegate to the chord children directly
                            processChord(chord);
                            timeCounter = timeCounter.plus(chord.getDuration());
                        }
                    }

                    //                    // Need an ending forward?
                    //                    if (!stack.isImplicit() && !stack.isFirstHalf()) {
                    //                        Rational termination = voice.getTermination();
                    //
                    //                        if ((termination != null) && (termination.compareTo(Rational.ZERO) < 0)) {
                    //                            Rational delta = termination.opposite();
                    //                            insertForward(delta, voice.getLastChord());
                    //                            timeCounter = timeCounter.plus(delta);
                    //                        }
                    //                    }
                }

                // Orphan small chords with no standard chord on their right, after last voice
                if (voice == measure.getVoices().get(measure.getVoices().size() - 1)) {
                    final List<SmallChordInter> trailing = orphanGraces.get(null);

                    if (trailing != null) {
                        processOrphans(trailing);
                    }
                }

                current.endVoice();
            }

            // A measure with no voice at all may still contain small notes (e.g. a cadenza)
            if (measure.getVoices().isEmpty()) {
                final List<SmallChordInter> trailing = orphanGraces.get(null);

                if (trailing != null) {
                    processOrphans(trailing);

                    current.endVoice();
                }
            }

            // Clefs that occur after time slots, if any
            clefIters.push(null, null);

            // Wedges that occur after time slots, if any
            wedgeIters.flush(timeCounter);

            // Right Barline
            if (!measure.isDummy()) {
                processBarline(measure.getRightPartBarline(), RightLeftMiddle.RIGHT);
            }

            // Multiple rest?
            if (stack.isMultiRest()) {
                insertMultipleRest(stack);
            }

            if (!repeats.isEmpty()) {
                final MeasureRepeatInter repeatSign = repeats.iterator().next();
                final int slashes = repeatSign.getShape().getSlashCount();

                // Insert "measure-repeat" element in measure attributes, unless already started
                if (!current.repeatStarted) {
                    final MeasureStyle measureStyle = factory.createMeasureStyle();
                    final MeasureRepeat repeat = factory.createMeasureRepeat();

                    repeat.setSlashes(new BigInteger("" + slashes));
                    repeat.setType(StartStop.START);
                    measureStyle.setMeasureRepeat(repeat);
                    getAttributes().getMeasureStyle().add(measureStyle);

                    current.repeatStarted = true;
                }

                // Copy logical content of proper preceding measure(s), w/o physical info
                // One measure per slash
                // TODO: take into account the number symbol if any above the measure repeat sign
                final List<Measure> toCopy = new ArrayList<>();

                Measure precMeasure = measure.getPrecedingInScore();
                int countLeft = slashes;
                while (countLeft > 0 && precMeasure != null) {
                    if (precMeasure.getMeasureRepeats().isEmpty()) {
                        toCopy.add(0, precMeasure);
                        if (--countLeft == 0) {
                            break;
                        }
                    } else if (!toCopy.isEmpty()) {
                        // We need a whole sequence of "normal" measures (w/o measure repeat signs)
                        logger.warn("Abnormal measure sequence before repeat sign {}", measure);
                        break; // Safer!
                    }

                    precMeasure = precMeasure.getPrecedingInScore();
                }

                for (int i = 0, iMax = toCopy.size() - 1; i <= iMax; i++) {
                    final Measure sourceMeasure = toCopy.get(i);
                    current.repeatCopying = true;
                    logger.debug("{} copying {}", measure, sourceMeasure);
                    processMeasure(sourceMeasure);

                    if (i < iMax) {
                        // Allocate a new Measure
                        current.pmMeasure = factory.createScorePartwisePartMeasure();
                        current.pmPart.getMeasure().add(current.pmMeasure);
                        current.pmMeasure.setNumber(
                                stack.getScoreId(current.pageMeasureIdOffset) + "+" + (i + 1));
                    }

                    current.repeatCopying = false;
                }
            }
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", measure, current.page, ex);

            if (current.pmMeasure != null) {
                current.pmPart.getMeasure().remove(current.pmMeasure);
            }
        }

        // Safer...
        current.endMeasure();
        tupletNumbers.clear();
        isFirst.measure = false;
    }

    //-------------//
    // processNote //
    //-------------//
    private void processNote (AbstractNoteInter note)
    {
        try {
            if (note.isVip()) {
                logger.info("VIP Visiting {}", note);
            }

            final SIGraph sig = note.getSig();
            final Staff staff = note.getStaff();
            final AbstractChordInter chord = note.getChord();
            final boolean isFirstInChord = chord.getNotes().indexOf(note) == 0;

            current.note = note;
            current.pmNote = factory.createNote();

            // For first note in chord
            if (isFirstInChord) {
                if (!current.measure.isDummy() && !current.repeatCopying) {
                    // Chord events (direction, pedal, dynamics, articulation, pause, ornament, etc)
                    for (Relation rel : sig.edgesOf(chord)) {
                        final Inter other = sig.getOppositeInter(chord, rel);

                        if (rel instanceof ChordSentenceRelation) {
                            processDirection((SentenceInter) other);
                        } else if (rel instanceof ChordBowRelation) {
                            processBow((BowInter) other);
                        } else if (rel instanceof ChordPedalRelation) {
                            processPedal((PedalInter) other);
                        } else if (rel instanceof ChordDynamicsRelation) {
                            processDynamics((DynamicsInter) other);
                        } else if (rel instanceof ChordArticulationRelation) {
                            processArticulation((ArticulationInter) other);
                        } else if (rel instanceof ChordPauseRelation) {
                            processPause((AbstractPauseInter) other);
                        } else if (rel instanceof ChordOrnamentRelation) {
                            processOrnament((OrnamentInter) other);
                        } else if (rel instanceof ChordArpeggiatoRelation) {
                            processArpeggiato((ArpeggiatoInter) other);
                        } else if (rel instanceof FermataChordRelation) {
                            processFermata((FermataInter) other, null);
                        } else if (rel instanceof ChordNameRelation) {
                            processChordName((ChordNameInter) other);
                        }
                    }
                }
            } else {
                // Chord indication for every other note
                current.pmNote.setChord(new Empty());
            }

            // Rest?
            boolean isMeasureRest = false;

            if (note.getShape().isRest()) {
                Rest rest = factory.createRest();
                RestChordInter restChord = (RestChordInter) chord;

                // Rest for the whole measure?
                if (current.measure.isDummy() || current.measure.isMeasureRest(restChord)) {
                    rest.setMeasure(YesNo.YES);
                    isMeasureRest = true;
                }

                if (!current.measure.isDummy() && !staff.isOneLineStaff()) {
                    // Set displayStep & displayOctave for rest
                    rest.setDisplayStep(stepOf(note.getStep()));
                    rest.setDisplayOctave(note.getOctave() + getOctaveShift(note));
                }

                current.pmNote.setRest(rest);
            } else {
                final HeadChordInter headChord = (HeadChordInter) chord;

                if (!current.measure.isDummy()) {
                    // Grace? (every note of a grace chord is marked, not just the first, and
                    // also a head of it read at full size: written as a plain note, it lengthened
                    // the voice and every voice written after it started late)
                    if ((chord instanceof SmallChordInter) || note.getShape().isSmallHead()) {
                        Grace grace = factory.createGrace();
                        current.pmNote.setGrace(grace);

                        if (current.graceMakeTime != null) {
                            grace.setMakeTime(current.graceMakeTime);
                            current.graceMakeTime = null;
                        }

                        // Slash?
                        if (headChord.hasSlash()) {
                            grace.setSlash(YesNo.YES);
                        }
                    }
                }

                if (staff.isOneLineStaff()) {
                    // Unpitched, single line considered as E4
                    Unpitched unpitched = factory.createUnpitched();
                    unpitched.setDisplayStep(Step.E);
                    unpitched.setDisplayOctave(4);
                    current.pmNote.setUnpitched(unpitched);
                } else if (current.isDrumPart) {
                    // Unpitched 5-line percussion staff
                    Unpitched unpitched = factory.createUnpitched();
                    unpitched.setDisplayStep(stepOf(note.getStep()));
                    unpitched.setDisplayOctave(note.getOctave());
                    current.pmNote.setUnpitched(unpitched);
                } else {
                    // Pitch
                    Pitch pitch = factory.createPitch();
                    pitch.setStep(stepOf(note.getStep()));
                    pitch.setOctave(note.getOctave() + getOctaveShift(note));

                    // Alter?
                    HeadInter head = (HeadInter) note;
                    Key key = current.keys.get(staff.getIndexInPart());
                    Integer fifths = (key != null) ? key.getFifths().intValue() : null;
                    int alter = head.getAlteration(fifths);

                    if (alter != 0) {
                        pitch.setAlter(new BigDecimal(alter));
                    }

                    current.pmNote.setPitch(pitch);
                }

                // Non-oval notehead motif?
                final HeadMotif motif = note.getShape().getHeadMotif();
                if (motif != HeadMotif.oval && motif != HeadMotif.small) {
                    final Notehead notehead = factory.createNotehead();
                    switch (motif) {
                        case cross -> notehead.setValue(NoteheadValue.X);
                        case diamond -> notehead.setValue(NoteheadValue.DIAMOND);
                        case triangle -> notehead.setValue(NoteheadValue.INVERTED_TRIANGLE);
                        case circle -> notehead.setValue(NoteheadValue.CIRCLE_X);
                    }
                    current.pmNote.setNotehead(notehead);
                }
            }

            // Default-x (use left side of the note wrt measure)
            if (!current.measure.isDummy() && !current.repeatCopying) {
                int noteLeft = note.getCenterLeft().x;
                current.pmNote.setDefaultX(
                        toTenths(noteLeft - current.measure.getAbscissa(LEFT, staff)));
            }

            // Tuplet factor?
            if (chord.getTupletFactor() != null) {
                TimeModification timeModification = factory.createTimeModification();
                timeModification.setActualNotes(
                        new BigInteger("" + chord.getTupletFactor().actualDen));
                timeModification.setNormalNotes(
                        new BigInteger("" + chord.getTupletFactor().actualNum));

                TupletInter tuplet = chord.getTuplet();
                Rational chordDur = chord.getDurationSansDotOrTuplet();

                if (!chordDur.equals(tuplet.getBaseDuration())) {
                    timeModification.setNormalType(getNoteTypeName(tuplet.getBaseDuration()));
                }

                current.pmNote.setTimeModification(timeModification);

                // Tuplet start/stop?
                if (isFirstInChord) {
                    List<AbstractChordInter> embraced = tuplet.getChords();

                    if ((embraced.get(0) == chord) || (embraced.get(
                            embraced.size() - 1) == chord)) {
                        processTuplet(tuplet);
                    }
                }
            }

            // Duration (not for grace note)
            if (current.pmNote.getGrace() == null) {
                try {
                    final Rational dur;

                    if (chord.isMeasureRest()) {
                        final MeasureStack stack = current.measure.getStack();
                        Rational measureDur = stack.getActualDuration();

                        // A measure made only of grace notes (e.g. a cadenza) has no duration
                        if ((measureDur == null) || (measureDur.compareTo(Rational.ZERO) <= 0)) {
                            measureDur = stack.getExpectedDuration();
                        }

                        dur = (measureDur != null) ? measureDur : Rational.ONE; // Not too bad...
                    } else {
                        dur = chord.getDuration();
                    }

                    current.pmNote.setDuration(new BigDecimal(current.page.simpleDurationOf(dur)));
                } catch (Exception ex) {
                    if (current.page.getDurationDivisor() != null) {
                        logger.warn("Not able to get duration of {} in {}", note, current.page, ex);
                    }
                }
            }

            // Instrument (for unpitched percussion)
            Shape noteShape = note.getShape();
            if (!noteShape.isRest() && current.isDrumPart) {
                // Find a midi instrument with the correct head motif and pitch
                HeadMotif motif = noteShape.getHeadMotif();
                int notePitch = note.getIntegerPitch();

                // Special case for circle-x notehead with pitch -5 or 5:
                // These should be sounded as midi instrument Open Hi-Hat, midi# 46,
                // having notehead shape NOTEHEAD_CROSS, integer pitch -3.
                // All other circle-x notes should sound as instrument with ordinary
                // x head shape at the integer pitch of the note at hand.
                if (motif == HeadMotif.circle) {
                    motif = HeadMotif.cross;
                    if (notePitch == -5 || notePitch == 5) {
                        notePitch = -3;
                    }
                } else if (motif == HeadMotif.small) {
                    motif = HeadMotif.oval;
                }

                final HeadInter head = (HeadInter) note;
                final PlayingInter playing = head.getPlayingSign();
                final Shape sign = (playing != null) ? playing.getShape() : null;
                final MotifSign ms = new MotifSign(motif, sign);
                final DrumSet drumSet = DrumSet.getInstance();
                final int lineCount = staff.getLineCount();
                final Map<Integer, Map<DrumSet.MotifSign, DrumInstrument>> staffSet = drumSet
                        .getStaffSet(lineCount);
                if (staffSet == null) {
                    logger.warn("No drum set defined for staff size {}", lineCount);
                } else {
                    final Map<DrumSet.MotifSign, DrumInstrument> map = staffSet.get(notePitch);
                    Instrument instrument = null;

                    if (map != null) {
                        final DrumInstrument drum = map.get(ms);
                        if (drum != null) {
                            instrument = factory.createInstrument();
                            instrument.setId(current.instrumentMap.get(drum.sound.getMidi()));
                            current.pmNote.getInstrument().add(instrument);
                        }
                    }

                    if (instrument == null) {
                        logger.warn("No instrument for note {} {}", note, ms);
                    }
                }
            }

            // Voice
            Voice voice = chord.getVoice();

            if ((voice == null) && (chord instanceof SmallChordInter)) {
                voice = current.voice; // A grace chord belongs to the voice being written
            }

            if (voice != null) {
                current.pmNote.setVoice("" + voice.getId());
            } else if (chord instanceof SmallChordInter) {
                current.pmNote.setVoice("1"); // Small notes of a measure with no voice
            } else {
                logger.warn("No voice for {}", chord);
            }

            // Type
            if (!current.measure.isDummy()) {
                if (!isMeasureRest) {
                    NoteType noteType = factory.createNoteType();
                    noteType.setValue(getNoteTypeName(note));
                    current.pmNote.setType(noteType);
                }
            }

            // For specific mirrored note
            if (note.getMirror() != null) {
                int fbn = note.getChord().getBeamsOrFlagsNumber();

                if ((fbn > 0) && (note.getShape() == Shape.NOTEHEAD_VOID)) {
                    // Indicate that the head should not be filled
                    //   <notehead filled="no">normal</notehead>
                    Notehead notehead = factory.createNotehead();
                    notehead.setFilled(YesNo.NO);
                    notehead.setValue(NoteheadValue.NORMAL);
                    current.pmNote.setNotehead(notehead);
                }
            }

            // Stem?
            if (chord.getStem() != null) {
                Stem pmStem = factory.createStem();
                Point tail = chord.getTailLocation();

                if (!staff.isOneLineStaff() && !current.repeatCopying) {
                    pmStem.setDefaultY(yOf(tail, staff));
                }

                if (tail.y < note.getCenter().y) {
                    pmStem.setValue(StemValue.UP);
                } else {
                    pmStem.setValue(StemValue.DOWN);
                }

                current.pmNote.setStem(pmStem);
            }

            // Staff?
            if (current.logicalPart.isMultiStaff()) {
                current.pmNote.setStaff(new BigInteger("" + (1 + staff.getIndexInPart())));
            }

            // Dots
            for (int i = 0; i < chord.getDotsNumber(); i++) {
                current.pmNote.getDot().add(factory.createEmptyPlacement());
            }

            if (!note.getShape().isRest()) {
                // Accidental?
                HeadInter head = (HeadInter) note;
                AlterInter alter = head.getAccidental();

                if (alter != null) {
                    Accidental accidental = factory.createAccidental();
                    accidental.setValue(accidentalValueOf(alter.getShape()));
                    current.pmNote.setAccidental(accidental);
                }

                // Beams?
                int beamCounter = 0;

                for (AbstractBeamInter beam : chord.getBeams()) {
                    Beam pmBeam = factory.createBeam();
                    pmBeam.setNumber(1 + beamCounter++);

                    if (beam.isHook()) {
                        if (beam.getCenter().x > chord.getStem().getCenter().x) {
                            pmBeam.setValue(BeamValue.FORWARD_HOOK);
                        } else {
                            pmBeam.setValue(BeamValue.BACKWARD_HOOK);
                        }
                    } else {
                        List<AbstractChordInter> chords = beam.getChords();

                        if (chords.get(0) == chord) {
                            pmBeam.setValue(BeamValue.BEGIN);
                        } else if (chords.get(chords.size() - 1) == chord) {
                            pmBeam.setValue(BeamValue.END);
                        } else {
                            pmBeam.setValue(BeamValue.CONTINUE);
                        }
                    }

                    current.pmNote.getBeam().add(pmBeam);
                }

                // Fingering?
                final FingeringInter fingering = head.getFingering();
                if (fingering != null) {
                    final Fingering pmFingering = factory.createFingering();
                    pmFingering.setValue(fingering.getSymbolString());
                    pmFingering.setPlacement(
                            fingering.getCenter().y < head.getCenter().y ? AboveBelow.ABOVE
                                    : AboveBelow.BELOW);
                    pmFingering.setDefaultY(yOf(fingering.getCenter(), staff));

                    getTechnical().getUpBowOrDownBowOrHarmonic().add(
                            factory.createTechnicalFingering(pmFingering));
                }

                // Plucking?
                final PluckingInter plucking = head.getPlucking();
                if (plucking != null) {
                    final PlacementText placement = factory.createPlacementText();
                    placement.setValue(plucking.getSymbolString());
                    placement.setPlacement(
                            plucking.getCenter().y < head.getCenter().y ? AboveBelow.ABOVE
                                    : AboveBelow.BELOW);
                    placement.setDefaultY(yOf(plucking.getCenter(), staff));

                    getTechnical().getUpBowOrDownBowOrHarmonic().add(
                            factory.createTechnicalPluck(placement));
                }
            }

            if (!current.measure.isDummy()) {
                // Ties / Slurs
                for (Relation rel : sig.getRelations(note, SlurHeadRelation.class)) {
                    processSlur((SlurInter) sig.getOppositeInter(note, rel));
                }

                // Lyrics?
                if (isFirstInChord) {
                    for (Relation rel : sig.getRelations(chord, ChordSyllableRelation.class)) {
                        processSyllable((LyricItemInter) sig.getOppositeInter(chord, rel));
                    }
                }
            }

            // Everything is OK
            current.pmMeasure.getNoteOrBackupOrForward().add(current.pmNote);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", note, current.page, ex);
        }

        // Safer...
        current.endNote();
    }

    //-----------------//
    // processOrnament //
    //-----------------//
    @SuppressWarnings("unchecked")
    private void processOrnament (OrnamentInter ornament)
    {
        try {
            logger.debug("Visiting {}", ornament);

            final BigDecimal defaultY = yOf(ornament.getCenter2D(), ornament.getStaff());
            JAXBElement<?> element = getOrnamentObject(ornament, defaultY);

            // For tremolo we use defaultY, while for other ornaments we use relative placement
            if (!(ornament instanceof TremoloInter)) {
                // Placement
                Class<?> classe = element.getDeclaredType();
                Method method = classe.getMethod("setPlacement", AboveBelow.class);
                method.invoke(
                        element.getValue(),
                        (ornament.getCenter().y < current.note.getCenter().y) ? AboveBelow.ABOVE
                                : AboveBelow.BELOW);
            }

            // Include in ornaments collection
            getOrnaments().getTrillMarkOrTurnOrDelayedTurn().add(element);
        } catch (IllegalAccessException | IllegalArgumentException | NoSuchMethodException
                | SecurityException | InvocationTargetException ex) {
            logger.warn("Error visiting " + ornament, ex);
        }
    }

    //-------------//
    // processPart //
    //-------------//
    private void processPart (Part part)
    {
        try {
            logger.debug("Processing {}", part);

            // Reset numbers
            octaveShiftNumbers.clear();

            // Delegate to measures
            for (Measure measure : part.getMeasures()) {
                if (!measure.getStack().isCautionary()) {
                    processMeasure(measure);
                }
            }
        } catch (Exception ex) {
            logger.warn("Error visiting {}", part, ex);
        }
    }

    //-----------------//
    // processPartList //
    //-----------------//
    private void processPartList ()
    {
        logger.debug("Processing PartList for {}", score);

        PartList partList = factory.createPartList();
        scorePartwise.setPartList(partList);

        // Allocate & initialize a ScorePart instance for each logical part
        Map<LogicalPart, ScorePartwise.Part> partMap = new LinkedHashMap<>();

        for (LogicalPart p : score.getLogicalParts()) {
            ScorePartwise.Part pmPart = createScorePart(p);
            partMap.put(p, pmPart);
            partList.getPartGroupOrScorePart().add(pmPart.getId());
        }

        // Then, stub by stub, populate all ScorePartwise.Part instances in parallel
        final List<SheetStub> scoreStubs = score.getStubs();
        logger.info("Exporting sheet(s): {}", Book.ids(scoreStubs));

        for (SheetStub stub : scoreStubs) {
            processStub(stub, partMap);
        }
    }

    //--------------//
    // processPause //
    //--------------//
    private void processPause (AbstractPauseInter pause)
    {
        try {
            logger.debug("Visiting {}", pause);

            final Point center = pause.getCenter();
            final Staff staff = current.note.getStaff();

            final JAXBElement<?> element = getPauseObject(pause.getShape());

            // Placement
            final Class<?> classe = element.getDeclaredType();

            Method method = classe.getMethod("setPlacement", AboveBelow.class);
            method.invoke(
                    element.getValue(),
                    (center.y < current.note.getCenter().y) ? AboveBelow.ABOVE : AboveBelow.BELOW);

            // Default-X
            method = classe.getMethod("setDefaultX", BigDecimal.class);
            method.invoke(
                    element.getValue(),
                    toTenths(center.x - current.measure.getAbscissa(LEFT, staff)));

            // Default-Y
            method = classe.getMethod("setDefaultY", BigDecimal.class);
            method.invoke(element.getValue(), yOf(center, staff));

            // Include in Articulations
            getArticulations().getAccentOrStrongAccentOrStaccato().add(element);
        } catch (IllegalAccessException | IllegalArgumentException | NoSuchMethodException
                | SecurityException | InvocationTargetException ex) {
            logger.warn("Error visiting " + pause, ex);
        }
    }

    //--------------//
    // processPedal //
    //--------------//
    private void processPedal (PedalInter pedal)
    {
        try {
            logger.debug("Visiting {}", pedal);

            Direction direction = new Direction();
            DirectionType directionType = new DirectionType();
            Pedal pmPedal = new Pedal();

            // No line (for the time being)
            pmPedal.setLine(YesNo.NO);

            // Sound
            Sound sound = factory.createSound();
            direction.setSound(sound);

            // Start / Stop type
            if (pedal.getShape() == Shape.PEDAL_MARK) {
                pmPedal.setType(PedalType.START);
                sound.setDamperPedal("yes");
            } else {
                pmPedal.setType(PedalType.STOP);
                sound.setDamperPedal("no");
            }

            // Staff?
            Staff staff = current.note.getStaff();
            insertStaffId(direction, staff);

            // Reference point (bottom left)
            Rectangle bounds = pedal.getBounds();
            Point refPoint = new Point(bounds.x, bounds.y + bounds.height);
            pmPedal.setHalign(LeftCenterRight.LEFT);

            // default-x
            pmPedal.setDefaultX(toTenths(refPoint.x - current.measure.getAbscissa(LEFT, staff)));

            // default-y
            pmPedal.setDefaultY(yOf(refPoint, staff));

            // Placement
            direction.setPlacement(
                    (refPoint.y < current.note.getCenter().y) ? AboveBelow.ABOVE
                            : AboveBelow.BELOW);

            // Everything is OK
            directionType.setPedal(pmPedal);
            direction.getDirectionType().add(directionType);
            current.pmMeasure.getNoteOrBackupOrForward().add(direction);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", pedal, current.page, ex);
        }
    }

    //------------------//
    // processRehearsal //
    //------------------//
    private void processRehearsal (RehearsalInter rehearsal)
    {
        try {
            logger.debug("Visiting {}", rehearsal);

            final Staff staff = rehearsal.getStaff();
            final String content = rehearsal.getValue();
            final Direction direction = new Direction();
            final Point2D location = rehearsal.getLocation();

            final DirectionType directionType = new DirectionType();
            direction.getDirectionType().add(directionType);

            // Placement
            direction.setPlacement(AboveBelow.ABOVE);

            final FormattedTextId fti = factory.createFormattedTextId();
            fti.setValue(content);

            if (rehearsal.getEnclosure() != null) {
                fti.setEnclosure(EnclosureShape.RECTANGLE);
            }

            // default-y
            fti.setDefaultY(yOf(location, staff));

            // relative-x
            fti.setRelativeX(toTenths(location.getX() - current.measure.getAbscissa(LEFT, staff)));

            // Font information
            setFontInfo(fti, rehearsal);
            fti.setFontWeight(FontWeight.BOLD); // Enforce bold for rehearsals!

            directionType.getRehearsal().add(fti);

            current.pmMeasure.getNoteOrBackupOrForward().add(direction);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", rehearsal, current.page, ex);
        }
    }

    //--------------//
    // processScore //
    //--------------//
    /**
     * Allocate/populate everything that relates to the score instance and its children.
     */
    private void processScore ()
    {
        try {
            logger.debug("Processing {}", score);

            final Book book = score.getBook();
            final Page firstPage = score.getFirstPage();

            // No version inserted: Let the marshalling class handle it

            {
                // Work? (reference to larger work)

                //                // Movement? (number/title of this score as a movement)
                //                // Using score ID within containing book
                //                if (firstPage.isMovementStart()) {
                //                    scorePartwise.setMovementNumber("" + score.getId());
                //                    scorePartwise.setMovementTitle("[Audiveris detected movement]");
                //                }

                // Identification
                Identification identification = factory.createIdentification();

                // Source
                try {
                    identification.setSource(book.getSomeInputPath().toAbsolutePath().toString());
                } catch (Exception ex) {
                    logger.warn("No input information for {}", book);
                }

                // Encoding
                Encoding encoding = factory.createEncoding();
                scorePartwise.setIdentification(identification);

                // [Encoding]/Software
                encoding.getEncodingDateOrEncoderOrSoftware().add(
                        factory.createEncodingSoftware(
                                WellKnowns.TOOL_NAME + " " + WellKnowns.TOOL_REF));

                // [Encoding]/EncodingDate
                // Let the Marshalling class handle it

                // [Encoding]/Supports
                // 1/ Attributes of 'print' element
                for (String attribute : new String[] { "new-system", "new-page" }) {
                    final Supports supports = factory.createSupports();
                    supports.setElement("print");
                    supports.setType(YesNo.YES);
                    supports.setAttribute(attribute);
                    supports.setValue("yes");
                    encoding.getEncodingDateOrEncoderOrSoftware().add(
                            factory.createEncodingSupports(supports));
                }
                // 2/ Other elements
                for (String element : new String[] { "accidental", "beam", "stem" }) {
                    final Supports supports = factory.createSupports();
                    supports.setElement(element);
                    supports.setType(YesNo.YES);
                    encoding.getEncodingDateOrEncoderOrSoftware().add(
                            factory.createEncodingSupports(supports));
                }

                identification.setEncoding(encoding);
            }

            {
                // Defaults
                final Defaults defaults = new Defaults();

                // [Defaults]/Scaling (using first page)
                if (current.scale == null) {
                    current.scale = firstPage.getSheet().getScale();
                }

                if (current.scale != null) {
                    Scaling scaling = factory.createScaling();
                    defaults.setScaling(scaling);
                    // Assuming 300 DPI
                    scaling.setMillimeters(
                            new BigDecimal(
                                    String.format(
                                            Locale.US,
                                            "%.4f",
                                            (current.scale.getInterline() * 25.4 * 4) / 300)));
                    scaling.setTenths(new BigDecimal(40));

                    // [Defaults]/PageLayout (using first page)
                    PageLayout pageLayout = factory.createPageLayout();
                    defaults.setPageLayout(pageLayout);
                    pageLayout.setPageHeight(
                            toTenths(firstPage.getSheet().getHeight()) //
                                    .add(pageVerticalMargin).add(pageVerticalMargin));
                    pageLayout.setPageWidth(
                            toTenths(firstPage.getSheet().getWidth()) //
                                    .add(pageHorizontalMargin).add(pageVerticalMargin));

                    PageMargins pageMargins = factory.createPageMargins();
                    pageMargins.setType(MarginType.BOTH);
                    pageMargins.setLeftMargin(pageHorizontalMargin);
                    pageMargins.setRightMargin(pageHorizontalMargin);
                    pageMargins.setTopMargin(pageVerticalMargin);
                    pageMargins.setBottomMargin(pageVerticalMargin);
                    pageLayout.getPageMargins().add(pageMargins);
                }

                // [Defaults]/LyricFont
                Font lyricFont = TextFont.TEXT_FONT_BASE;
                LyricFont pmLyricFont = factory.createLyricFont();
                pmLyricFont.setFontFamily(lyricFont.getName());
                pmLyricFont.setFontSize("" + TextFont.TEXT_FONT_BASE.getSize());

                if (lyricFont.isItalic()) {
                    pmLyricFont.setFontStyle(FontStyle.ITALIC);
                }

                defaults.getLyricFont().add(pmLyricFont);
                scorePartwise.setDefaults(defaults);
            }

            // Score source
            source.setFile(book.getSomeInputPath().toAbsolutePath().toString());
            source.encodeScore(scorePartwise);

            // PartList & sequence of parts
            if (score.getLogicalParts() != null) {
                processPartList();
            }
        } catch (Exception ex) {
            logger.warn("Error visiting {} {}", score, ex.toString(), ex);
        }
    }

    //-----------------//
    // processSentence //
    //-----------------//
    // For stand-alone sentences (not linked to a note)
    private void processSentence (SentenceInter sentence)
    {
        try {
            logger.debug("Visiting {}", sentence);

            final TextRole role = sentence.getRole();
            TypedText typedText = null;

            switch (role) {
                case Title -> ///getWork().setWorkTitle(sentence.getValue());
                        scorePartwise.setMovementTitle(sentence.getValue());

                case Number -> ///getWork().setWorkNumber(sentence.getValue());
                        scorePartwise.setMovementNumber(sentence.getValue());

                case Rights -> {
                    typedText = factory.createTypedText();
                    typedText.setValue(sentence.getValue());
                    scorePartwise.getIdentification().getRights().add(typedText);
                }

                case CreatorArranger, CreatorComposer, CreatorLyricist, Creator -> {
                    typedText = factory.createTypedText();
                    typedText.setValue(sentence.getValue());

                    // Additional type information?
                    switch (role) {
                        case CreatorArranger -> typedText.setType("arranger");
                        case CreatorComposer -> typedText.setType("composer");
                        case CreatorLyricist -> typedText.setType("lyricist");
                        default -> {}
                    }

                    scorePartwise.getIdentification().getCreator().add(typedText);
                }

                case UnknownRole -> {}

                default -> {
                    // LyricItem, Direction, Metronome, ChordName are handled through related Note
                    // Rehearsal is handled directly through its containing measure
                    return;
                }
            }

            // Credits
            Credit pmCredit = factory.createCredit();
            // For MusicXML, page # is counted from 1, whatever the pageIndex
            pmCredit.setPage(new BigInteger("" + (1 + score.getPageIndex(current.page))));

            if (typedText != null) {
                final String type = typedText.getType();

                if (type != null) {
                    final JAXBElement jeType = factory.createCreditCreditType(type);
                    pmCredit.getCreditTypeOrLinkOrBookmark().add(jeType);
                }
            }

            FormattedText creditWords = factory.createFormattedText();
            creditWords.setValue(sentence.getValue());

            // Font information
            setFontInfo(creditWords, sentence);

            // Position is relative to sheet (with margins!)
            Point2D pt = sentence.getLocation();
            creditWords.setDefaultX(toTenths(pt.getX()).add(pageHorizontalMargin));
            creditWords.setDefaultY(
                    toTenths(current.page.getSheet().getHeight() - pt.getY())//
                            .add(pageVerticalMargin));
            final JAXBElement jeCreditWords = factory.createCreditCreditWords(creditWords);
            pmCredit.getCreditTypeOrLinkOrBookmark().add(jeCreditWords);
            scorePartwise.getCredit().add(pmCredit);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", sentence, current.page, ex);
        }
    }

    //-------------//
    // processSlur //
    //-------------//
    /**
     * Export slur data.
     * <p>
     * This method is called from each linked note head (typically two for left and right sides, but
     * only one for an orphan slur).
     * So, if the slur is orphan, this method must also export the continuing end point.
     * This does not apply for ties, since Bézier info is not needed for ties.
     *
     * @param slur slur to export (tie or standard slur).
     */
    private void processSlur (SlurInter slur)
    {
        try {
            logger.debug("Visiting {}", slur);

            // Note contextual data
            final boolean isStart = slur.getHead(LEFT) == current.note;

            if (slur.isTie()) {
                // Tie element
                // A note has at most one tie start and one tie stop (a head may be linked to
                // more than one tie)
                final StartStop tieType = isStart ? StartStop.START : StartStop.STOP;

                if (current.pmNote.getTie().stream().noneMatch(t -> t.getType() == tieType)) {
                    Tie tie = factory.createTie();
                    tie.setType(tieType);
                    current.pmNote.getTie().add(tie);
                }

                // Tied element (no number needed, no bezier info, no continuation point)
                Tied tied = factory.createTied();

                // Tied type
                tied.setType(isStart ? TiedType.START : TiedType.STOP);

                // Tied orientation
                if (isStart) {
                    tied.setOrientation(slur.isAbove() ? OverUnder.OVER : OverUnder.UNDER);
                }

                getNotations().getTiedOrSlurOrTuplet().add(tied);
            } else {
                // Number attribute
                Integer num = getSlurNumber(slur);

                if (isStart) {
                    addSlur(slur, num, LEFT, false);

                    if (slur.getHead(RIGHT) == null) {
                        addSlur(slur, num, RIGHT, true);
                    }
                } else {
                    if (slur.getHead(LEFT) == null) {
                        addSlur(slur, num, LEFT, true);
                    }

                    addSlur(slur, num, RIGHT, false);
                }
            }
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", slur, current.page, ex);
        }
    }

    //-------------//
    // processStub //
    //-------------//
    /**
     * Process the sheet stub at hand, by appending part material for each part
     *
     * @param stub    the stub to process
     * @param partMap the map of parts to populateMeasure
     */
    private void processStub (SheetStub stub,
                              Map<LogicalPart, ScorePartwise.Part> partMap)
    {
        logger.debug("Processing {}", stub);

        final Integer sheetPageId = score.getSheetPageId(stub.getNumber());

        // This should never occur if processStub() is called only on score relevant stubs
        if (sheetPageId == null) {
            return;
        }

        final Sheet sheet = stub.getSheet();
        final Page page = sheet.getPages().get(sheetPageId - 1);

        source.encodePage(page, scorePartwise);

        current.page = page;
        current.pageMeasureIdOffset = score.getMeasureIdOffset(page);
        current.scale = page.getSheet().getScale();
        page.resetDurationDivisor();

        isFirst.page = score.isFirst(page);
        isFirst.system = true;
        isFirst.measure = true;
        isFirst.part = true;

        for (Entry<LogicalPart, ScorePartwise.Part> entry : partMap.entrySet()) {
            processLogicalPart(entry.getKey(), entry.getValue());
            isFirst.part = false;
        }
    }

    //-----------------//
    // processSyllable //
    //-----------------//
    private void processSyllable (LyricItemInter syllable)
    {
        if (syllable.getValue() != null) {
            Lyric pmLyric = factory.createLyric();
            BigDecimal defaultY = yOf(syllable.getLocation(), syllable.getStaff());
            pmLyric.setDefaultY(defaultY);
            pmLyric.setPlacement((defaultY.intValue() >= 0) ? AboveBelow.ABOVE : AboveBelow.BELOW);
            pmLyric.setNumber("" + syllable.getLyricLine().getNumber());

            TextElementData pmText = factory.createTextElementData();
            pmText.setValue(syllable.getValue());
            pmLyric.getElisionAndSyllabicAndText().add(getSyllabic(syllable.getSyllabicType()));
            pmLyric.getElisionAndSyllabicAndText().add(pmText);

            current.pmNote.getLyric().add(pmLyric);
        }
    }

    //---------------//
    // processSystem //
    //---------------//
    /**
     * Allocate/populate everything that directly relates to this system in the current
     * logicalPart.
     * The rest of processing is directly delegated to the parts
     *
     * @param system the system to export
     */
    private void processSystem (SystemInfo system)
    {
        try {
            logger.debug("Processing {}", system);

            current.system = system;
            current.multipleRests = system.getSig().inters(MultipleRestInter.class);
            isFirst.measure = true;

            final Part systemPart = system.getPartById(current.logicalPart.getId());

            if (systemPart != null) {
                current.isDrumPart = systemPart.isDrumPart();
                processPart(systemPart);
            } else {
                // Need to build a dummy system Part on-the-fly
                // Based on the first usable (i.e. not tablature) part
                final Part dummyPart = system.getFirstStandardPart().createDummyPart(
                        current.logicalPart.getId());
                current.isDrumPart = dummyPart.isDrumPart();
                processPart(dummyPart);
            }

            // Sentences in system
            if (isFirst.part) {
                for (Inter inter : system.getSig().inters(SentenceInter.class)) {
                    processSentence((SentenceInter) inter);
                }
            }

            // If we have exported a measure, we are no longer in the first system
            if (!isFirst.measure) {
                isFirst.system = false;
            }
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", system, current.page, ex);
        }
    }

    //-------------//
    // processTime //
    //-------------//
    private void processTime (AbstractTimeInter timeSig)
    {
        logger.debug("Visiting {}", timeSig);
        processTime(timeSig.getNumerator(), timeSig.getDenominator(), timeSig.getShape());
    }

    //-------------//
    // processTime //
    //-------------//
    private void processTime (int num,
                              int den,
                              Shape shape)
    {
        final Time time = factory.createTime();

        // Beats
        time.getTimeSignature().add(factory.createTimeBeats("" + num));

        // BeatType
        time.getTimeSignature().add(factory.createTimeBeatType("" + den));

        // Symbol?
        if (shape != null) {
            switch (shape) {
                case COMMON_TIME -> time.setSymbol(TimeSymbol.COMMON);
                case CUT_TIME -> time.setSymbol(TimeSymbol.CUT);

                default -> {}
            }
        }

        final List<Time> times = getAttributes().getTime();
        times.add(time);
    }

    //---------------//
    // processTuplet //
    //---------------//
    private void processTuplet (TupletInter tuplet)
    {
        try {
            logger.debug("Visiting {}", tuplet);

            Tuplet pmTuplet = factory.createTuplet();

            // Brackets
            if (constants.avoidTupletBrackets.isSet()) {
                pmTuplet.setBracket(YesNo.NO);
            }

            // Placement (for start only)
            if (tuplet.getChords().get(0) == current.note.getChord()) {
                pmTuplet.setPlacement(
                        (tuplet.getCenter().y <= current.note.getCenter().y) ? AboveBelow.ABOVE
                                : AboveBelow.BELOW);
            }

            // Type
            pmTuplet.setType(
                    (tuplet.getChords().get(0) == current.note.getChord()) ? StartStop.START
                            : StartStop.STOP);

            // Number
            Integer num = tupletNumbers.get(tuplet);

            if (num != null) {
                pmTuplet.setNumber(num);
                tupletNumbers.remove(tuplet); // Release the number
            } else {
                // Determine first available number
                for (num = 1; num <= MAX_LEVEL_NUMBER; num++) {
                    if (!tupletNumbers.containsValue(num)) {
                        tupletNumbers.put(tuplet, num);
                        pmTuplet.setNumber(num);

                        break;
                    }
                }
            }

            getNotations().getTiedOrSlurOrTuplet().add(pmTuplet);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", tuplet, current.page, ex);
        }
    }

    //--------------//
    // processWedge //
    //--------------//
    /**
     * Export the start or the stop of a wedge.
     *
     * @param wedge         the wedge
     * @param side          LEFT for the start, RIGHT for the stop
     * @param referenceNote a note of the related chord
     * @param delta         time from the current position to the wedge event
     */
    private void processWedge (WedgeInter wedge,
                               HorizontalSide side,
                               AbstractNoteInter referenceNote,
                               Rational delta)
    {
        try {
            logger.debug("Visiting {}", wedge);

            Direction direction = factory.createDirection();
            DirectionType directionType = factory.createDirectionType();
            Wedge pmWedge = factory.createWedge();

            // Number, to tell apart the wedges that overlap
            final Integer number = (side == LEFT) ? openWedge(wedge)
                    : current.openWedges.remove(wedge);

            if (number == null) {
                return; // A stop with no start
            }

            pmWedge.setNumber(number);

            // Spread
            pmWedge.setSpread(toTenths(wedge.getSpread(side)));

            // Staff?
            Staff staff = referenceNote.getStaff();
            insertStaffId(direction, staff);

            // Start or stop?
            final Point2D refPoint;

            if (side == LEFT) {
                Point2D top = wedge.getLine1().getP1();
                Point2D bot = wedge.getLine2().getP1();
                refPoint = new Point2D.Double(
                        (top.getX() + bot.getX()) / 2.0,
                        (top.getY() + bot.getY()) / 2.0);

                // Type
                Shape shape = wedge.getShape();
                pmWedge.setType(
                        (shape == Shape.CRESCENDO) ? WedgeType.CRESCENDO : WedgeType.DIMINUENDO);

                // Placement
                direction.setPlacement(
                        (refPoint.getY() < referenceNote.getCenter().y) ? AboveBelow.ABOVE
                                : AboveBelow.BELOW);

                // default-y
                pmWedge.setDefaultY(yOf(refPoint, staff));
            } else { // It's a stop
                pmWedge.setType(WedgeType.STOP);

                Point2D top = wedge.getLine1().getP2();
                Point2D bot = wedge.getLine2().getP2();
                refPoint = new Point2D.Double(
                        (top.getX() + bot.getX()) / 2.0,
                        (top.getY() + bot.getY()) / 2.0);
            }

            // default-x using note left side (No offset for the time being)
            pmWedge.setDefaultX(toTenths(refPoint.getX() - referenceNote.getCenterLeft().x));

            // Everything is OK
            directionType.setWedge(pmWedge);
            direction.getDirectionType().add(directionType);

            if (!delta.equals(Rational.ZERO)) {
                final Offset offset = factory.createOffset();
                offset.setValue(new BigDecimal(current.page.simpleDurationOf(delta)));
                offset.setSound(YesNo.YES);
                direction.setOffset(offset);
            }

            current.pmMeasure.getNoteOrBackupOrForward().add(direction);
        } catch (Exception ex) {
            logger.warn("Error visiting {} in {}", wedge, current.page, ex);
        }
    }

    //-----------//
    // openWedge //
    //-----------//
    /**
     * Register a wedge as started.
     *
     * @param wedge the wedge to start
     * @return the lowest number not used by the other wedges under way, or null if all are used
     */
    private Integer openWedge (WedgeInter wedge)
    {
        for (int number = 1; number <= MAX_WEDGE_NUMBER; number++) {
            if (!current.openWedges.containsValue(number)) {
                current.openWedges.put(wedge, number);

                return number;
            }
        }

        return null;
    }

    //-------------//
    // setFontInfo //
    //-------------//
    private void setFontInfo (FormattedText formattedText,
                              SentenceInter sentence)
    {
        FontInfo fontInfo = sentence.getMeanFont();
        formattedText.setFontSize("" + sentence.getExportedFontSize());

        // Family
        if (fontInfo.isSerif) {
            formattedText.setFontFamily("serif");
        } else if (fontInfo.isMonospaced) {
            formattedText.setFontFamily("monospace");
        } else {
            formattedText.setFontFamily("sans-serif");
        }

        // Italic?
        if (fontInfo.isItalic) {
            formattedText.setFontStyle(FontStyle.ITALIC);
        }

        // Bold?
        if (fontInfo.isBold) {
            formattedText.setFontWeight(FontWeight.BOLD);
        }
    }

    //-------------//
    // setFontInfo //
    //-------------//
    private void setFontInfo (FormattedTextId formattedTextId,
                              SentenceInter sentence)
    {
        FontInfo fontInfo = sentence.getMeanFont();
        formattedTextId.setFontSize("" + sentence.getExportedFontSize());

        // Family
        if (fontInfo.isSerif) {
            formattedTextId.setFontFamily("serif");
        } else if (fontInfo.isMonospaced) {
            formattedTextId.setFontFamily("monospace");
        } else {
            formattedTextId.setFontFamily("sans-serif");
        }

        // Italic?
        if (fontInfo.isItalic) {
            formattedTextId.setFontStyle(FontStyle.ITALIC);
        }

        // Bold?
        if (fontInfo.isBold) {
            formattedTextId.setFontWeight(FontWeight.BOLD);
        }
    }

    //----------//
    // toTenths //
    //----------//
    /**
     * Convert a distance expressed in pixels to a string value
     * expressed in tenths of interline.
     *
     * @param dist the distance in pixels
     * @return the number of tenths as a string
     */
    private BigDecimal toTenths (double dist)
    {
        return new BigDecimal("" + (int) Math.rint((10f * dist) / current.scale.getInterline()));
    }

    //-----//
    // yOf //
    //-----//
    /**
     * Report the musicXML staff-based Y value of a Point.
     * This method is safer than the other one which simply accepts a (de-typed) double ordinate.
     *
     * @param point the pixel point
     * @param staff the related staff
     * @return the upward-oriented ordinate WRT staff top line (in tenths)
     */
    private BigDecimal yOf (Point2D point,
                            Staff staff)
    {
        double staffTopY = staff.getFirstLine().yAt(point.getX());

        return toTenths(staffTopY - point.getY());
    }

    //~ Static Methods -----------------------------------------------------------------------------

    //----------//
    // areEqual //
    //----------//
    /**
     * Check whether the two Clef instances are equal.
     *
     * @param left  one clef
     * @param right another clef
     * @return true if equal
     */
    private static boolean areEqual (Clef left,
                                     Clef right)
    {
        return Objects.equals(left.getNumber(), right.getNumber()) && Objects.equals(
                left.getSign(),
                right.getSign()) && Objects.equals(left.getLine(), right.getLine()) && Objects
                        .equals(left.getClefOctaveChange(), right.getClefOctaveChange());
    }

    //----------//
    // areEqual //
    //----------//
    private static boolean areEqual (Key left,
                                     Key right)
    {
        return left.getFifths().equals(right.getFifths());
    }

    //-------//
    // build //
    //-------//
    /**
     * Visit the whole score tree and build the corresponding ScorePartwise.
     *
     * @param score the score to export (cannot be null)
     * @return the populated ScorePartwise
     * @throws InterruptedException if the thread has been interrupted
     * @throws ExecutionException   if a checked exception was thrown
     */
    public static ScorePartwise build (Score score)
        throws InterruptedException, ExecutionException
    {
        Objects.requireNonNull(score, "Trying to export a null score");

        final PartwiseBuilder builder = new PartwiseBuilder(score);

        builder.processScore();

        return builder.scorePartwise;
    }

    //---------//
    // preload //
    //---------//
    /**
     * Empty static method, just to trigger class elaboration (and thus JAXB context).
     */
    public static void preload ()
    {
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //---------------//
    // ClefIterators //
    //---------------//
    /**
     * Class to handle the insertion of clefs in a measure.
     * If needed, this class could be reused for some attribute other than clef,
     * such as key signature or time signature (if these attributes can indeed
     * occur in the middle of a measure. To be checked).
     */
    private class ClefIterators
    {
        /** Containing measure. */
        private final Measure measure;

        /** Staves of the containing part. */
        private final List<Staff> staves;

        /** Per staff, iterator on Clefs sorted by abscissa. */
        private final Map<Staff, ListIterator<ClefInter>> iters;

        ClefIterators (Measure measure)
        {
            this.measure = measure;

            staves = measure.getPart().getStaves();

            // Temporary map: staff -> staff's clefs
            Map<Staff, List<ClefInter>> map = new LinkedHashMap<>();

            for (ClefInter clef : measure.getClefs()) {
                Staff staff = clef.getStaff();
                List<ClefInter> list = map.get(staff);

                if (list == null) {
                    map.put(staff, list = new ArrayList<>());
                }

                list.add(clef);
            }

            // Populate iterators
            iters = new LinkedHashMap<>();

            for (Map.Entry<Staff, List<ClefInter>> entry : map.entrySet()) {
                List<ClefInter> list = entry.getValue(); // Already sorted by full center abscissa
                iters.put(entry.getKey(), list.listIterator());
            }
        }

        /**
         * Push as far as possible the relevant clefs iterators, according to the
         * current abscissa offset.
         *
         * @param xOffset       the abscissa offset of chord to be exported, if any
         * @param specificStaff a specific staff, or null for all staves within current part
         */
        public void push (Integer xOffset,
                          Staff specificStaff)
        {
            if (xOffset != null) {
                MeasureStack stack = measure.getStack();

                for (Staff staff : staves) {
                    List<Staff> theStaff = Collections.singletonList(staff);

                    if ((specificStaff == null) || (staff == specificStaff)) {
                        final ListIterator<ClefInter> it = iters.get(staff);

                        // Check pending clef WRT current abscissa offset
                        if ((it != null) && it.hasNext()) {
                            final ClefInter clef = it.next();

                            if (measure.isDummy() /// || measure.isTemporary()
                                    || (stack.getXOffset(clef.getCenter(), theStaff) <= xOffset)) {
                                // Consume this clef
                                processClef(clef);
                            } else {
                                // Reset iterator
                                it.previous();
                            }
                        }
                    }
                }
            } else {
                // Flush all iterators
                for (ListIterator<ClefInter> it : iters.values()) {
                    while (it.hasNext()) {
                        processClef(it.next());
                    }
                }
            }
        }
    }

    //------------//
    // TimedWedge //
    //------------//
    /**
     * Helper class to keep track of a wedge event (start or stop) and its timing.
     */
    private static class TimedWedge
    {
        final WedgeInter wedge;

        final HorizontalSide side;

        final AbstractNoteInter referenceNote;

        final Rational timeOffset;

        TimedWedge (WedgeInter wedge,
                    HorizontalSide side,
                    AbstractNoteInter referenceNote,
                    Rational timeOffset)
        {
            this.wedge = wedge;
            this.side = side;
            this.referenceNote = referenceNote;
            this.timeOffset = timeOffset;
        }
    }

    //----------------//
    // WedgeIterators //
    //----------------//
    /**
     * Class to handle the insertion of wedges in a measure.
     * Wedges are collected for the whole measure and sorted by time offset,
     * to ensure that a wedge 'stop' never occurs before a 'start' in the MusicXML stream,
     * even if they are linked to different voices.
     */
    private class WedgeIterators
    {
        /** Sorted list of wedge events in this measure. */
        private final List<TimedWedge> events = new ArrayList<>();

        /** Iterator on events. */
        private ListIterator<TimedWedge> it;

        WedgeIterators (Measure measure)
        {
            final SIGraph sig = measure.getStack().getSystem().getSig();

            for (Inter inter : sig.inters(WedgeInter.class)) {
                final WedgeInter wedge = (WedgeInter) inter;
                final AbstractChordInter left = wedge.getChord(LEFT);
                final AbstractChordInter right = wedge.getChord(RIGHT);

                if ((left == null) || (right == null)) {
                    continue; // MusicXML needs both a start and a stop
                }

                if ((left.getMeasure() != measure) && (right.getMeasure() != measure)) {
                    continue;
                }

                if ((left.getTimeOffset() == null) || (right.getTimeOffset() == null)) {
                    // Chord not placed in time: drop the wedge, not the whole measure
                    logger.info("{} skipped, a chord has no time offset", wedge);
                    continue;
                }

                // We take the first note of the chord as reference
                if (left.getMeasure() == measure) {
                    events.add(
                            new TimedWedge(
                                    wedge,
                                    LEFT,
                                    (AbstractNoteInter) left.getNotes().get(0),
                                    left.getTimeOffset()));
                }

                if (right.getMeasure() == measure) {
                    events.add(
                            new TimedWedge(
                                    wedge,
                                    RIGHT,
                                    (AbstractNoteInter) right.getNotes().get(0),
                                    getStopTime(wedge, left, right)));
                }
            }

            // Sort by time offset, and for same offset, a wedge stops before the next one starts
            Collections.sort(
                    events,
                    Comparator.comparing((TimedWedge event) -> event.timeOffset).thenComparing(
                            event -> event.side == LEFT));

            it = events.listIterator();
        }

        /**
         * Report when a wedge stops in the measure of its right chord.
         * <p>
         * This is the start of the chord, or its end for a wedge that goes on far after the chord,
         * or that would have no duration.
         */
        private Rational getStopTime (WedgeInter wedge,
                                      AbstractChordInter left,
                                      AbstractChordInter right)
        {
            final Rational start = right.getTimeOffset();
            final boolean empty = (left.getMeasure() == right.getMeasure()) && (start.compareTo(
                    left.getTimeOffset()) <= 0);

            if (!empty && !wedge.isEndingBeyond()) {
                return start;
            }

            final MeasureStack stack = right.getMeasure().getStack();
            final Rational duration = (stack.getActualDuration() != null) //
                    ? stack.getActualDuration()
                    : stack.getExpectedDuration();
            final Rational end = (right.getEndTime() != null) ? right.getEndTime() : duration;

            if (end == null) {
                return start;
            }

            return ((duration != null) && (end.compareTo(duration) > 0) && (duration.compareTo(
                    start) > 0)) ? duration : end;
        }

        /**
         * Push as far as possible the relevant wedge events, according to the
         * current time offset.
         *
         * @param timeOffset the time offset of the current position in measure
         */
        public void push (Rational timeOffset)
        {
            while (it.hasNext()) {
                final TimedWedge event = it.next();

                if (event.timeOffset.compareTo(timeOffset) > 0) {
                    it.previous();

                    break;
                }

                process(event, timeOffset);
            }
        }

        /**
         * Push all the remaining events.
         *
         * @param timeOffset the time offset of the current position, at the end of the last voice
         */
        public void flush (Rational timeOffset)
        {
            while (it.hasNext()) {
                process(it.next(), timeOffset);
            }
        }

        private void process (TimedWedge event,
                              Rational position)
        {
            processWedge(
                    event.wedge,
                    event.side,
                    event.referenceNote,
                    event.timeOffset.minus(position));
        }
    }

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.Integer minCadenzaChords = new Constant.Integer(
                "chords",
                4,
                "Minimum number of orphan small chords in a row to be played as a cadenza");

        private final Constant.Ratio cadenzaChordQuarters = new Constant.Ratio(
                0.25,
                "Duration of each chord of a cadenza, in quarters");

        private final Constant.Boolean exportOrphanGraces = new Constant.Boolean(
                false,
                "Should small chords linked to no standard chord (cadenza) be exported as graces?");

        private final Constant.Ratio maxPoorHeadGrade = new Constant.Ratio(
                0.3,
                "Maximum grade for a poor head, which does not break a beamed group of graces");

        private final Constant.Integer pageHorizontalMargin = new Constant.Integer(
                "tenths",
                80,
                "Page horizontal margin");

        private final Constant.Integer pageVerticalMargin = new Constant.Integer(
                "tenths",
                80,
                "Page vertical margin");

        private final Constant.Boolean avoidTupletBrackets = new Constant.Boolean(
                false,
                "Should we avoid brackets for all tuplets");

        private final Constant.Integer multirestDefaultValue = new Constant.Integer(
                "count",
                1,
                "Default value for multirest measure count");
    }

    //---------//
    // Current //
    //---------//
    /** Keep references of all current entities. */
    private static class Current
    {
        // Duration to make for the next grace note, if any
        BigDecimal graceMakeTime;

        // Score dependent
        Work pmWork;

        // Part dependent
        LogicalPart logicalPart;

        Boolean isDrumPart;

        // Map midi instrument number to ScoreInstrument for lookup during note export
        // TODO: The map should eventually have a second key, the part number
        // But so far we only have one possible set of unpitched percussion instruments
        Map<Integer, ScoreInstrument> instrumentMap;

        ScorePartwise.Part pmPart;

        // Page dependent
        Page page;

        /** The wedges started and not yet stopped, with their numbers. */
        final Map<WedgeInter, Integer> openWedges = new LinkedHashMap<>();

        int pageMeasureIdOffset;

        Scale scale;

        // System dependent
        SystemInfo system;

        List<Inter> multipleRests;

        // Measure dependent
        Measure measure;

        boolean repeatStarted; // True when in a sequence of repeated measures

        boolean repeatCopying; // True when copying measure pure logical content

        ScorePartwise.Part.Measure pmMeasure;

        final TreeMap<Integer, Key> keys = new TreeMap<>();

        Voice voice;

        Attributes pmAttributes;

        // Note dependent
        AbstractNoteInter note;

        Note pmNote;

        Notations pmNotations;

        // Cleanup at end of measure
        void endMeasure ()
        {
            measure = null;
            pmMeasure = null;
            voice = null;
            pmAttributes = null;

            endVoice();
        }

        // Cleanup at end of note
        void endNote ()
        {
            note = null;
            pmNote = null;
            pmNotations = null;
        }

        // Cleanup at end of voice
        void endVoice ()
        {
            voice = null;
            pmAttributes = null;

            endNote();
        }
    }

    //---------//
    // IsFirst //
    //---------//
    /** Composite flag to help drive processing of any entity. */
    private static class IsFirst
    {
        /** We are writing the first part of the score */
        boolean part;

        /** We are writing the first page of the score */
        boolean page;

        /** We are writing the first system in the current page */
        boolean system;

        /** We are writing the first measure in current system (in current logicalPart) */
        boolean measure;

        @Override
        public java.lang.String toString ()
        {
            StringBuilder sb = new StringBuilder();

            if (part) {
                sb.append(" firstPart");
            }

            if (page) {
                sb.append(" firstPage");
            }

            if (system) {
                sb.append(" firstSystem");
            }

            if (measure) {
                sb.append(" firstMeasure");
            }

            return sb.toString();
        }
    }

    //--------------//
    // MeasurePrint //
    //--------------//
    /**
     * Handles the print element for a measure.
     */
    private class MeasurePrint
    {
        private final Measure measure;

        private final Print pmPrint;

        /** Needed to remove the element if not actually used. */
        private boolean used = false;

        MeasurePrint (Measure measure)
        {
            this.measure = measure;

            // Allocate and insert Print immediately (before any attribute or note element)
            // It will later be removed if not actually used in the measure
            pmPrint = factory.createPrint();
            current.pmMeasure.getNoteOrBackupOrForward().add(pmPrint);
        }

        private Print getPrint ()
        {
            used = true;

            return pmPrint;
        }

        private void populatePrint ()
        {
            // New system?
            if (isFirst.measure && !isFirst.system) {
                getPrint().setNewSystem(YesNo.YES);
            }

            // New page?
            if (!isFirst.page && isFirst.system && isFirst.measure) {
                getPrint().setNewPage(YesNo.YES);
            }

            // SystemLayout?
            if (isFirst.measure && !measure.isDummy()) {
                SystemLayout systemLayout = factory.createSystemLayout();

                // SystemMargins
                SystemMargins systemMargins = factory.createSystemMargins();
                systemLayout.setSystemMargins(systemMargins);
                systemMargins.setLeftMargin(toTenths(current.system.getLeft()));
                systemMargins.setRightMargin(
                        toTenths(
                                current.page.getSheet().getWidth() - current.system.getLeft()
                                        - current.system.getWidth()));

                if (isFirst.system) {
                    // TopSystemDistance
                    systemLayout.setTopSystemDistance(toTenths(current.system.getTop()));
                } else {
                    // SystemDistance
                    SystemInfo prevSystem = current.system.getPrecedingInPage();
                    systemLayout.setSystemDistance(
                            toTenths(current.system.getTop() - prevSystem.getBottom()));
                }

                getPrint().setSystemLayout(systemLayout);
            }

            // StaffLayout for all staves in this logicalPart, except 1st system staff
            if (isFirst.measure && !measure.isDummy()) {
                SystemInfo system = measure.getStack().getSystem();

                for (Staff staff : measure.getPart().getStaves()) {
                    if (!isFirst.part || (staff.getIndexInPart() > 0)) {
                        try {
                            StaffLayout staffLayout = factory.createStaffLayout();
                            staffLayout.setNumber(
                                    new BigInteger("" + (1 + staff.getIndexInPart())));

                            int staffIndexInSystem = system.getStaves().indexOf(staff);

                            if (staffIndexInSystem > 0) {
                                Staff staffAbove = system.getStaves().get(staffIndexInSystem - 1);
                                staffLayout.setStaffDistance(
                                        toTenths(
                                                staff.getLeftY(TOP) - staffAbove.getLeftY(BOTTOM)));
                                getPrint().getStaffLayout().add(staffLayout);
                            }
                        } catch (Exception ex) {
                            logger.warn(
                                    "Error exporting staff layout system#" + current.system.getId()
                                            + " part#" + current.logicalPart.getId() + " staff#"
                                            + staff.getId() + " in " + current.page,
                                    ex);
                        }
                    }
                }
            }

            if (isFirst.measure) {
                StaffDetails staffDetails = factory.createStaffDetails();

                // Do not print artificial parts
                staffDetails.setPrintObject(measure.isDummy() ? YesNo.NO : YesNo.YES);

                // OneLineStaff?
                if (measure.getPart().getStaves().size() == 1) {
                    Staff staff = measure.getPart().getStaves().get(0);

                    if (staff.isOneLineStaff()) {
                        staffDetails.setStaffLines(BigInteger.ONE);
                    }
                }

                getAttributes().getStaffDetails().add(staffDetails);
            }

            // Measure numbering?
            if (isFirst.system && isFirst.measure) {
                MeasureNumbering pmNumbering = factory.createMeasureNumbering();

                if (isFirst.part) {
                    pmNumbering.setValue(MeasureNumberingValue.SYSTEM);
                } else {
                    pmNumbering.setValue(MeasureNumberingValue.NONE);
                }

                getPrint().setMeasureNumbering(pmNumbering);
            }
        }

        public void process ()
        {
            populatePrint();

            // Something to print actually?
            if (!used) {
                current.pmMeasure.getNoteOrBackupOrForward().remove(pmPrint);
            }
        }
    }
}
