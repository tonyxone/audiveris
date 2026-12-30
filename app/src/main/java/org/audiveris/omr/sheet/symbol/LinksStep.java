//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                        L i n k s S t e p                                       //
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

import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.score.Page;
import org.audiveris.omr.sheet.PartBarline;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.vector.VectorChecker;
import org.audiveris.omr.sheet.rhythm.Measure;
import org.audiveris.omr.sheet.rhythm.MeasureFiller;
import org.audiveris.omr.sheet.rhythm.MeasureStack;
import org.audiveris.omr.sig.BeamHeadCleaner;
import org.audiveris.omr.sig.SigReducer;
import org.audiveris.omr.sig.inter.OctaveShiftInter;
import org.audiveris.omr.sig.inter.HeadChordInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.LyricItemInter;
import org.audiveris.omr.sig.inter.RestInter;
import org.audiveris.omr.sig.inter.SentenceInter;
import org.audiveris.omr.sig.inter.SlurInter;
import org.audiveris.omr.sig.inter.TremoloInter;
import org.audiveris.omr.sig.inter.WordInter;
import org.audiveris.omr.sig.ui.AdditionTask;
import org.audiveris.omr.sig.ui.InterTask;
import org.audiveris.omr.sig.ui.SentenceRoleTask;
import org.audiveris.omr.sig.ui.UITask;
import org.audiveris.omr.sig.ui.UITask.OpKind;
import org.audiveris.omr.sig.ui.UITaskList;
import org.audiveris.omr.step.AbstractSystemStep;
import org.audiveris.omr.step.StepException;
import org.audiveris.omr.util.StopWatch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Class <code>LinksStep</code> implements <b>LINKS</b> step, which assigns relations between
 * certain symbols and makes a final reduction.
 *
 * @author Hervé Bitteur
 */
public class LinksStep
        extends AbstractSystemStep<Void>
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(LinksStep.class);

    /** Classes that may impact texts. */
    private static final Set<Class<?>> forTexts;

    /** All impacting classes. */
    private static final Set<Class<?>> impactingClasses;

    static {
        forTexts = new LinkedHashSet<>();
        forTexts.add(WordInter.class);
        forTexts.add(SentenceInter.class);
    }

    static {
        impactingClasses = new LinkedHashSet<>();
        impactingClasses.addAll(forTexts);
    }

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new <code>LinksStep</code> object.
     */
    public LinksStep ()
    {
    }

    //~ Methods ------------------------------------------------------------------------------------

    //----------//
    // doEpilog //
    //----------//
    @Override
    protected void doEpilog (Sheet sheet,
                             Void context)
        throws StepException
    {
        // Measure stacks may have been merged
        for (Page page : sheet.getPages()) {
            page.numberMeasures();
        }

        // Check for ties in same staff, now that head alterations and clef changes are available
        for (SystemInfo system : sheet.getSystems()) {
            List<Inter> systemHeadChords = system.getSig().inters(HeadChordInter.class);

            for (Inter inter : system.getSig().inters(SlurInter.class)) {
                SlurInter slur = (SlurInter) inter;
                slur.checkStaffTie(systemHeadChords);
            }
        }
    }

    //--------------//
    // dropFarRests //
    //--------------//
    /**
     * Drop the poor rests lying far from their staff.
     * <p>
     * Two stacked digits of a fingering look like a quarter rest, and the 7 of a bar number or
     * of a tempo like an eighth rest. The rest of a voice may be that far, but it is then as
     * good as any other rest.
     *
     * @param system the system to process
     */
    private void dropFarRests (SystemInfo system)
    {
        for (Inter inter : system.getSig().inters(RestInter.class)) {
            final RestInter rest = (RestInter) inter;

            if (rest.isRemoved() || rest.isManual() || (rest.getPitch() == null)) {
                continue;
            }

            final double pitch = Math.abs(rest.getPitch());
            final double grade = rest.getGrade();

            if (((rest.getShape() == Shape.QUARTER_REST) //
                    && (pitch >= constants.minFarQuarterRestPitch.getValue())
                    && (grade < constants.minFarQuarterRestGrade.getValue()))
                    || ((pitch >= constants.minFarRestPitch.getValue())
                            && (grade < constants.minFarRestGrade.getValue()))) {
                logger.debug("S#{} far {} dropped", system.getId(), rest);
                rest.remove();
            }
        }
    }

    //----------//
    // doSystem //
    //----------//
    @Override
    public void doSystem (SystemInfo system,
                          Void context)
        throws StepException
    {
        final StopWatch watch = new StopWatch("LinksStep doSystem #" + system.getId());

        // A vector PDF tells which symbols are really drawn
        watch.start("VectorChecker");
        VectorChecker.checkSymbols(system);

        // Digits read as rests far from their staff
        dropFarRests(system);

        // Fill each measure with all detected clef(s) and key if any
        // Because key change detection requires access to effective clef and key
        new MeasureFiller(system).process();

        // Octave signs whose value was read as a word, or that only the PDF tells,
        // or whose value is left of a dotted line
        OctaveShiftInter.fromWords(system);
        OctaveShiftInter.fromDrawn(system);
        OctaveShiftInter.fromDashes(system);

        watch.start("SymbolsLinker");
        new SymbolsLinker(system).process();

        // Reduction
        watch.start("reduceLinks");
        new SigReducer(system, true).reduceLinks();

        mergeStacksOfRemovedBarlines(system);

        // Aggregate tremolos whenever needed
        TremoloInter.aggregate(system);

        // Complete each measure with clef(s) and key if any
        new MeasureFiller(system).process();

        // Purge deleted lyrics from containing part
        new InterCleaner(system).purgeContainers();

        // Remove all Beam-Head relations, now useless
        new BeamHeadCleaner(system).process();

        // Remove all free glyphs?
        if (constants.removeFreeGlyphs.isSet()) {
            system.clearFreeGlyphs();
        }

        if (constants.printWatch.isSet()) {
            watch.print();
        }
    }

    //--------//
    // impact //
    //--------//
    @Override
    public void impact (UITaskList seq,
                        OpKind opKind)
    {
        logger.debug("LINKS impact {} {}", opKind, seq);

        for (UITask task : seq.getTasks()) {
            if (task instanceof InterTask interTask) {
                final Inter inter = interTask.getInter();

                if (isImpactedBy(inter.getClass(), forTexts)) {
                    final SystemInfo system = inter.getSig().getSystem();

                    switch (inter) {
                        case LyricItemInter item -> {
                            if ((opKind != OpKind.UNDO) && task instanceof AdditionTask) {
                                final int profile = Math.max(
                                        item.getProfile(),
                                        system.getProfile());
                                item.mapToChord(profile);
                            }
                        }
                        case SentenceInter sentence -> {
                            if ((opKind != OpKind.UNDO) && task instanceof AdditionTask) {
                                sentence.link(system);
                            } else if (task instanceof SentenceRoleTask roleTask) {
                                sentence.unlink(
                                        (opKind == OpKind.UNDO) //
                                                ? roleTask.getNewRole()
                                                : roleTask.getOldRole());
                                sentence.link(system);
                            }
                        }
                        default -> {}
                    }
                }
            }
        }
    }

    //--------------//
    // isImpactedBy //
    //--------------//
    @Override
    public boolean isImpactedBy (Class<?> classe)
    {
        return isImpactedBy(classe, impactingClasses);
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    //------------------------------//
    // mergeStacksOfRemovedBarlines //
    //------------------------------//
    /**
     * Merge each measure stack with the next one, when all the barlines between them
     * have been removed.
     * <p>
     * A weak barline, such as two aligned strokes of a mid-line key change, may survive the
     * MEASURES step and then lose to the key signature here. Its measure boundary would
     * remain with no barline, and both measures would fail later on (Debussy's Préludes
     * book 1, page 10).
     *
     * @param system the system to process
     */
    private static void mergeStacksOfRemovedBarlines (SystemInfo system)
    {
        for (int i = 0; i < system.getStacks().size() - 1;) {
            final MeasureStack stack = system.getStacks().get(i);
            final List<Measure> measures = stack.getMeasures();

            if (!measures.isEmpty() && measures.stream().allMatch(
                    m -> isRemoved(m.getRightPartBarline()))) {
                final MeasureStack rightStack = stack.getNextSibling();
                logger.info("Merging {} with right, its barlines removed", stack);
                stack.mergeWithRight(rightStack);
                system.removeStack(rightStack);
            } else {
                i++;
            }
        }
    }

    //-----------//
    // isRemoved //
    //-----------//
    private static boolean isRemoved (PartBarline partBarline)
    {
        return (partBarline != null) && partBarline.getStaffBarlines().stream().allMatch(
                Inter::isRemoved);
    }

    private static class Constants
            extends ConstantSet
    {
        private final Constant.Double minFarQuarterRestPitch = new Constant.Double(
                "pitch",
                7.0,
                "Minimum distance from staff middle line for a quarter rest to be far");

        private final Constant.Ratio minFarQuarterRestGrade = new Constant.Ratio(
                0.74,
                "Minimum grade for a far quarter rest");

        private final Constant.Double minFarRestPitch = new Constant.Double(
                "pitch",
                11.0,
                "Minimum distance from staff middle line for any rest to be far");

        private final Constant.Ratio minFarRestGrade = new Constant.Ratio(
                0.64,
                "Minimum grade for a far rest of any kind");

        private final Constant.Boolean printWatch = new Constant.Boolean(
                false,
                "Should we print out the stop watch?");

        private final Constant.Boolean removeFreeGlyphs = new Constant.Boolean(
                false,
                "Should we remove all free glyphs?");
    }
}
