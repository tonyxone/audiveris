//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                       S i g R e d u c e r                                      //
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
package org.audiveris.omr.sig;

import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.glyph.ShapeSet;
import org.audiveris.omr.math.GeoOrder;
import org.audiveris.omr.math.GeoUtil;
import org.audiveris.omr.math.LineUtil;
import org.audiveris.omr.math.Rational;
import org.audiveris.omr.sheet.Part;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.rhythm.Measure;
import org.audiveris.omr.sheet.stem.BeamLinker;
import org.audiveris.omr.sheet.vector.VectorSymbols;
import org.audiveris.omr.sheet.vector.VectorChecker;
import org.audiveris.omr.sig.inter.AbstractBeamInter;
import org.audiveris.omr.sig.inter.AbstractChordInter;
import org.audiveris.omr.sig.inter.AbstractFlagInter;
import org.audiveris.omr.sig.inter.AbstractNoteInter;
import org.audiveris.omr.sig.inter.AbstractPitchedInter;
import org.audiveris.omr.sig.inter.AbstractTimeInter;
import org.audiveris.omr.sig.inter.AlterInter;
import org.audiveris.omr.sig.inter.ArpeggiatoInter;
import org.audiveris.omr.sig.inter.AugmentationDotInter;
import org.audiveris.omr.sig.inter.BarlineInter;
import org.audiveris.omr.sig.inter.BeamGroupInter;
import org.audiveris.omr.sig.inter.BeamHookInter;
import org.audiveris.omr.sig.inter.BeamInter;
import org.audiveris.omr.sig.inter.ClefInter;
import org.audiveris.omr.sig.inter.EnsembleHelper;
import org.audiveris.omr.sig.inter.FretInter;
import org.audiveris.omr.sig.inter.HeadChordInter;
import org.audiveris.omr.sig.inter.HeadInter;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.inter.KeyAlterInter;
import org.audiveris.omr.sig.inter.LedgerInter;
import org.audiveris.omr.sig.inter.MeasureCountInter;
import org.audiveris.omr.sig.inter.RestInter;
import org.audiveris.omr.sig.inter.SentenceInter;
import org.audiveris.omr.sig.inter.SlurInter;
import org.audiveris.omr.sig.inter.SmallBeamInter;
import org.audiveris.omr.sig.inter.StaffBarlineInter;
import org.audiveris.omr.sig.inter.StemInter;
import org.audiveris.omr.sig.inter.StringSymbolInter;
import org.audiveris.omr.sig.inter.TimeNumberInter;
import org.audiveris.omr.sig.inter.TupletInter;
import org.audiveris.omr.sig.inter.WedgeInter;
import org.audiveris.omr.sig.inter.WordInter;
import org.audiveris.omr.sig.relation.AbstractConnection;
import org.audiveris.omr.sig.relation.AlterHeadRelation;
import org.audiveris.omr.sig.relation.AugmentationRelation;
import org.audiveris.omr.sig.relation.BeamPortion;
import org.audiveris.omr.sig.relation.BeamStemRelation;
import org.audiveris.omr.sig.relation.ChordArticulationRelation;
import org.audiveris.omr.sig.relation.DoubleDotRelation;
import org.audiveris.omr.sig.relation.Exclusion;
import static org.audiveris.omr.sig.relation.Exclusion.ExclusionCause.INCOMPATIBLE;
import static org.audiveris.omr.sig.relation.Exclusion.ExclusionCause.OVERLAP;
import org.audiveris.omr.sig.relation.HeadHeadRelation;
import org.audiveris.omr.sig.relation.HeadStemRelation;
import org.audiveris.omr.sig.relation.MeasureRepeatCountRelation;
import org.audiveris.omr.sig.relation.MultipleRestCountRelation;
import org.audiveris.omr.sig.relation.NoExclusion;
import org.audiveris.omr.sig.relation.Relation;
import org.audiveris.omr.sig.relation.StemPortion;
import static org.audiveris.omr.sig.relation.StemPortion.STEM_BOTTOM;
import static org.audiveris.omr.sig.relation.StemPortion.STEM_TOP;
import org.audiveris.omr.sig.relation.TimeTopBottomRelation;
import org.audiveris.omr.util.HorizontalSide;
import static org.audiveris.omr.util.HorizontalSide.LEFT;
import static org.audiveris.omr.util.HorizontalSide.RIGHT;
import org.audiveris.omr.util.Navigable;

import org.audiveris.omr.util.VerticalSide;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Class <code>SigReducer</code> deals with SIG reduction.
 * <ul>
 * <li>TODO: A small slur around a tuplet sign should be deleted (no interest).</li>
 * <li>TODO: A small slur around a dot should be deleted (it's a fermata instead).</li>
 * </ul>
 *
 * @author Hervé Bitteur
 */
public class SigReducer
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(SigReducer.class);

    /** Inter classes for which overlap detection is (currently) disabled. */
    private static final Class<?>[] disabledClasses = new Class<?>[] { BeamGroupInter.class,
            LedgerInter.class, SentenceInter.class, WedgeInter.class };

    /** Predicate for non-disabled overlap. */
    private static final Predicate<Inter> overlapPredicate = (Inter inter) -> {
        final Class<?> interClass = inter.getClass();

        for (Class<?> classe : disabledClasses) {
            if (classe.isAssignableFrom(interClass)) {
                return false;
            }
        }

        return true;
    };

    /**
     * Inter classes that can overlap with a beam.
     * NOTA: Barlines are no longer allowed to overlap with a beam
     */
    private static final Class<?>[] beamCompClasses = new Class<?>[] { AbstractBeamInter.class };

    /** Inter classes that can overlap with a slur. */
    private static final Class<?>[] slurCompClasses = new Class<?>[] { AbstractFlagInter.class,
            AlterInter.class, BarlineInter.class, StaffBarlineInter.class };

    /** Inter classes that can overlap with a stem. */
    private static final Class<?>[] stemCompClasses = new Class<?>[] { SlurInter.class,
            WedgeInter.class };

    //~ Instance fields ----------------------------------------------------------------------------

    /** The dedicated system. */
    @Navigable(false)
    private final SystemInfo system;

    /** Scale. */
    @Navigable(false)
    private final Scale scale;

    /** The related SIG. */
    private final SIGraph sig;

    /** Heads drawn by the PDF that got a second stem link. */
    private final Set<Inter> relinkedHeads = new LinkedHashSet<>();

    /** Should we purge weak inter instances?. */
    private final boolean purgeWeaks;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new <code>SigReducer</code> object.
     *
     * @param system     the related system
     * @param purgeWeaks true for purging weak inters
     */
    public SigReducer (SystemInfo system,
                       boolean purgeWeaks)
    {
        this.system = system;
        this.purgeWeaks = purgeWeaks;

        sig = system.getSig();
        scale = system.getSheet().getScale();
    }

    //~ Methods ------------------------------------------------------------------------------------

    //---------------//
    // analyzeChords //
    //---------------//
    /**
     * Analyze consistency of note heads & beams attached to a (good) stem.
     * <ul>
     * <li>All (standard) black, all (standard) void, all small black or all small void.
     * <li>All (standard) beams or all small beams.
     * <li>(standard) beams with (standard) heads only.
     * <li>Small beams with small heads only.
     * <li>A stem is in exclusion with any intersected head it is not linked with.
     * </ul>
     */
    private void analyzeChords ()
    {
        logger.debug("S#{} analyzeChords", system.getId());

        // All stems of the sig
        final List<Inter> stems = sig.inters(Shape.STEM);
        Collections.sort(stems, Inters.byReverseGrade);

        // All heads of the sig
        final List<Inter> allHeads = sig.inters(HeadInter.class);
        Collections.sort(allHeads, Inters.byAbscissa);

        // Stem Heads organized by shape
        final Map<Shape, Set<Inter>> heads = new EnumMap<>(Shape.class);

        // Stem Heads organized by shape intrinsic duration
        final Map<Rational, Set<Inter>> durs = new LinkedHashMap<>();

        // Stem Beams organized by size (standard vs small versions)
        final Map<Size, Set<Inter>> beams = new EnumMap<>(Size.class);

        for (Inter stem : stems) {
            if (stem.isVip()) {
                logger.info("VIP analyzeChords with {}", stem);
            }

            // Consider only good stems
            if (!stem.isGood()) {
                break; // Since stems collection is ordered by decreasing grade
            }

            heads.clear();
            durs.clear();
            beams.clear();

            // Heads intersected by current stem
            final List<Inter> intersectedHeads = intersectedHeads((StemInter) stem, allHeads);

            // Populate the various head & beam classes around this stem
            for (Relation rel : sig.edgesOf(stem)) {
                if (rel instanceof HeadStemRelation) {
                    final Inter head = sig.getEdgeSource(rel);
                    intersectedHeads.remove(head);

                    // By shape
                    final Shape shape = head.getShape();
                    Set<Inter> sSet = heads.get(shape);

                    if (sSet == null) {
                        heads.put(shape, sSet = new LinkedHashSet<>());
                    }

                    sSet.add(head);

                    // By duration
                    final Rational duration = shape.getNoteDuration();
                    Set<Inter> dSet = durs.get(duration);

                    if (dSet == null) {
                        durs.put(duration, dSet = new LinkedHashSet<>());
                    }

                    dSet.add(head);

                } else if (rel instanceof BeamStemRelation) {
                    Inter beam = sig.getEdgeSource(rel);
                    Size size = (beam instanceof SmallBeamInter) ? Size.SMALL : Size.STANDARD;
                    Set<Inter> set = beams.get(size);

                    if (set == null) {
                        beams.put(size, set = new LinkedHashSet<>());
                    }

                    set.add(beam);
                }
            }

            // A head intersected at the very place of a linked head of the other shape is its
            // twin: it gets the same link, and the two heads then compete by themselves
            for (Iterator<Inter> it = intersectedHeads.iterator(); it.hasNext();) {
                final HeadInter ih = (HeadInter) it.next();
                final HeadStemRelation twinRel = twinRelation((StemInter) stem, ih);

                if (twinRel != null) {
                    if (ih.isVip() || stem.isVip()) {
                        logger.info("VIP {} linked as a twin to {}", ih, stem);
                    }

                    sig.addEdge(ih, stem, twinRel.duplicate());
                    it.remove();
                }
            }

            // Exclusion between stem and each intersected (non-linked) head
            for (Inter ih : intersectedHeads) {
                sig.insertExclusion(stem, ih, Exclusion.ExclusionCause.OVERLAP);
            }

            // Mutual head exclusion between shapes with different size (small vs standard)
            final Set<Inter> smallHeads = new LinkedHashSet<>();
            final Set<Inter> stdHeads = new LinkedHashSet<>();
            for (Entry<Shape, Set<Inter>> headEntry : heads.entrySet()) {
                final Set<Inter> headSet = headEntry.getValue();
                if (headSet != null) {
                    if (headEntry.getKey().isSmallHead()) {
                        smallHeads.addAll(headSet);
                    } else {
                        stdHeads.addAll(headSet);
                    }
                }
            }
            exclude(smallHeads, stdHeads, INCOMPATIBLE);

            // Mutual head exclusion between shapes with different DURATION
            // Mutual head support within shapes with same DURATION
            final List<Set<Inter>> allDurSets = new ArrayList<>(durs.values());
            for (int is = 0; is < allDurSets.size(); is++) {
                final Set<Inter> oneDurSet = allDurSets.get(is);

                // Exclusion with other duration sets
                for (Set<Inter> otherDurSet : allDurSets.subList(is + 1, allDurSets.size())) {
                    for (Inter one : oneDurSet) {
                        for (Inter other : otherDurSet) {
                            if (!areDrawnApart(one, other)) {
                                sig.insertExclusion(one, other, INCOMPATIBLE);
                            }
                        }
                    }
                }

                // Support within same duration set
                final List<Inter> oneDurList = new ArrayList<>(oneDurSet);
                for (int i = 0; i < oneDurList.size(); i++) {
                    final Inter head = oneDurList.get(i);

                    for (Inter sameDur : oneDurList.subList(i + 1, oneDurList.size())) {
                        sig.insertSupport(head, sameDur, HeadHeadRelation.class);
                    }
                }
            }

            // Mutual beam exclusion based on beam size
            List<Size> beamSizes = new ArrayList<>(beams.keySet());

            for (int ic = 0; ic < (beamSizes.size() - 1); ic++) {
                Size c1 = beamSizes.get(ic);
                Set<Inter> set1 = beams.get(c1);

                for (Size c2 : beamSizes.subList(ic + 1, beamSizes.size())) {
                    Set<Inter> set2 = beams.get(c2);
                    exclude(set1, set2, INCOMPATIBLE);
                }
            }

            // Head/Beam exclusion based on size
            for (Entry<Size, Set<Inter>> beamEntry : beams.entrySet()) {
                final Size beamSize = beamEntry.getKey();
                final Set<Inter> beamSet = beamEntry.getValue();

                if (beamSize == Size.SMALL) {
                    // Small beams exclude all but small (oval) heads
                    for (Entry<Shape, Set<Inter>> headEntry : heads.entrySet()) {
                        if (!headEntry.getKey().isSmallHead()) {
                            final Set<Inter> headSet = headEntry.getValue();

                            if (headSet != null) {
                                exclude(beamSet, headSet, INCOMPATIBLE);
                            }
                        }
                    }
                } else {
                    // Standard beams may exclude small (oval) heads, unless they bear only small
                    // heads: a group of grace notes, read as small from the PDF, beamed by beams
                    // judged of standard size
                    if (!BeamLinker.allowSmallHeadOnStandardBeam()) {
                        final Set<Inter> mixedBeams = new LinkedHashSet<>(beamSet);
                        mixedBeams.removeIf(
                                beam -> isThin((AbstractBeamInter) beam) || bearsOnlySmallHeads(
                                        (AbstractBeamInter) beam));

                        for (Shape small : ShapeSet.HeadsOvalSmall) {
                            final Set<Inter> smallHeadSet = heads.get(small);

                            if (smallHeadSet != null) {
                                exclude(mixedBeams, smallHeadSet, INCOMPATIBLE);
                            }
                        }
                    }
                }
            }
        }
    }

    //---------------//
    // areDrawnApart //
    //---------------//
    /**
     * Tell whether a black head and a void head on the same stem are both drawn by the PDF, at
     * different places.
     * <p>
     * They are notes of two voices which share their stem (Chopin's Prelude op. 28 no. 15, page 1),
     * or whose stems are aligned (Beethoven's Sonate pathetique, page 8).
     *
     * @param h1 a head
     * @param h2 another head on the same stem
     * @return true if so
     */
    private boolean areDrawnApart (Inter h1,
                                   Inter h2)
    {
        return ((h1.getShape() == Shape.NOTEHEAD_BLACK && h2.getShape() == Shape.NOTEHEAD_VOID)
                || (h1.getShape() == Shape.NOTEHEAD_VOID && h2
                        .getShape() == Shape.NOTEHEAD_BLACK)) //
                && ((Math.abs(h1.getCenter().y - h2.getCenter().y) >= scale.toPixelsDouble(
                        constants.minMixedHeadsDy)) //
                        || (Math.abs(h1.getCenter().x - h2.getCenter().x) >= scale.toPixelsDouble(
                                constants.minMixedHeadsDx))) //
                && VectorChecker.isDrawn(h1) && VectorChecker.isDrawn(h2);
    }

    //--------//
    // isThin //
    //--------//
    /**
     * Tell whether a standard beam is so thin it could be a cue beam: it then leaves the
     * choice between small and standard heads on its stems to the heads themselves.
     */
    private boolean isThin (AbstractBeamInter beam)
    {
        return BeamLinker.isCueThick(beam, scale);
    }

    //---------------------//
    // bearsOnlySmallHeads //
    //---------------------//
    /**
     * Tell whether all the heads on the stems of a beam are small ones.
     * <p>
     * A standard head twinned with a better small head on the same stem does not count: on a scan
     * a small head is also matched, more poorly, as a standard head, which must not make the beam
     * defeat the small heads (the cadenza of Chopin's Nocturne op. 9 no. 2 on a scan).
     * Nor does a very weak standard head on a stem that bears a better small head: a ghost read
     * along a grace stem (the grace arpeggios of Mozart's Rondo alla Turca on a scan).
     */
    private boolean bearsOnlySmallHeads (AbstractBeamInter beam)
    {
        boolean any = false;

        for (StemInter stem : beam.getStems()) {
            final List<Inter> heads = new ArrayList<>();

            for (Relation rel : sig.getRelations(stem, HeadStemRelation.class)) {
                heads.add(sig.getOppositeInter(stem, rel));
            }

            for (Inter head : heads) {
                if (!head.getShape().isSmallHead() && !hasBetterSmallTwin(head, heads)) {
                    return false;
                }

                any = true;
            }
        }

        return any;
    }

    //--------------------//
    // hasBetterSmallTwin //
    //--------------------//
    /**
     * Tell whether a standard head gives way to a small head of better grade among the provided
     * heads of the same stem: a small head it overlaps, or any small head if it is very weak.
     */
    private static boolean hasBetterSmallTwin (Inter head,
                                               List<Inter> heads)
    {
        final Rectangle box = head.getBounds();
        final boolean weak = head.getGrade() < constants.maxGhostHeadGrade.getValue();

        for (Inter other : heads) {
            if (other.getShape().isSmallHead() && (other.getGrade() > head.getGrade())
                    && (weak || box.intersects(other.getBounds()))) {
                return true;
            }
        }

        return false;
    }

    //---------------------//
    // analyzeFrozenInters //
    //---------------------//
    /**
     * Browse all the frozen inters and simply delete any inter that conflicts with them.
     */
    private void analyzeFrozenInters ()
    {
        logger.debug("S#{} analyzeFrozenInters", system.getId());

        Set<Inter> toDelete = new LinkedHashSet<>();

        for (Inter inter : sig.vertexSet()) {
            if (inter.isFrozen()) {
                for (Relation rel : sig.getRelations(inter, Exclusion.class)) {
                    Inter other = sig.getOppositeInter(inter, rel);

                    if (other.isFrozen()) {
                        logger.error("Conflicting frozen inters {} & {}", inter, other);
                    } else {
                        toDelete.add(other);

                        if (other.isVip()) {
                            logger.info("VIP deleting {} conflicting with frozen {}", other, inter);
                        }
                    }
                }
            }
        }

        sig.deleteInters(toDelete);
    }
    //
    //    //------------------//
    //    // analyzeHeadStems //
    //    //------------------//
    //    /**
    //     * Check any head has at most one stem on left side and one stem on right side.
    //     * If not, the various stems on a same side are mutually exclusive.
    //     */
    //    private void analyzeHeadStems ()
    //    {
    //        logger.debug("S#{} analyzeHeadStems", system.getId());
    //
    //        final List<Inter> heads = sig.inters(ShapeSet.StemHeads);
    //
    //        for (Inter hi : heads) {
    //            HeadInter head = (HeadInter) hi;
    //
    //            // Retrieve connected stems into left and right sides
    //            Map<HorizontalSide, Set<StemInter>> map = head.getSideStems();
    //
    //            // Check each side
    //            for (Entry<HorizontalSide, Set<StemInter>> entry : map.entrySet()) {
    //                Set<StemInter> set = entry.getValue();
    //
    //                if (set.size() > 1) {
    //                    //HB sig.insertExclusions(set, Exclusion.ExclusionCause.OVERLAP);
    //                    //TODO:
    //                    // Instead of stem exclusion, we should disconnect head from some of these stems
    //                    // Either all the stems above or all the stems below
    //                }
    //            }
    //        }
    //    }
    //

    //----------------//
    // checkAbnormals //
    //----------------//
    /**
     * Remove the abnormal inters.
     *
     * @return the count of modifications done
     */
    private int checkAbnormals ()
    {
        logger.debug("S#{} checkAbnormals", system.getId());

        final Set<Inter> toRemove = sig.vertexSet().stream() //
                .filter(inter -> inter.isAbnormal()) //
                .filter(inter -> !inter.canStayAbnormal()) //
                .filter(inter -> !inter.isManual()) //
                .collect(Collectors.toCollection(LinkedHashSet::new));
        toRemove.forEach(inter -> inter.remove());

        return toRemove.size();
    }

    //--------------------//
    // checkArticulations //
    //--------------------//
    /**
     * Perform checks on chord articulations.
     * <p>
     * A chord cannot have several identical articulations.
     *
     * @return the count of modifications done
     */
    private int checkArticulations ()
    {
        logger.debug("S#{} checkArticulations", system.getId());

        int modifs = 0;
        final List<Inter> systemHeadChords = sig.inters(HeadChordInter.class);

        for (Inter inter : systemHeadChords) {
            final HeadChordInter chord = (HeadChordInter) inter;
            final Set<Relation> rels = sig.getRelations(chord, ChordArticulationRelation.class);

            if (rels.size() > 1) {
                final Point chordCenter = chord.getCenter();
                final Map<Shape, List<Inter>> artics = new LinkedHashMap<>();

                for (Relation rel : rels) {
                    final Inter artic = sig.getOppositeInter(chord, rel);
                    List<Inter> list = artics.get(artic.getShape());

                    if (list == null) {
                        artics.put(artic.getShape(), list = new ArrayList<>());
                    }

                    list.add(artic);
                }

                // Keep only the best articulation within the same articulation shape
                for (Entry<Shape, List<Inter>> entry : artics.entrySet()) {
                    final List<Inter> list = entry.getValue();
                    if (list.size() > 1) {
                        Collections.sort(list, Inters.byReverseGrade);

                        for (Inter artic : list.subList(1, list.size())) {
                            if (artic.isVip()) {
                                logger.info("VIP deleting redundant {}", artic);
                            }

                            artic.remove();
                            modifs++;
                        }
                    }
                }
            }
        }

        return modifs;
    }

    //-----------------------//
    // checkAugmentationDots //
    //-----------------------//
    /**
     * Perform checks on augmentation dots.
     * <p>
     * An augmentation dot needs a target to augment (note, rest or a first augmentation dot).
     *
     * @return the count of modifications done
     */
    private int checkAugmentationDots ()
    {
        logger.debug("S#{} checkAugmentationDots", system.getId());

        int modifs = 0;
        final List<Inter> dots = sig.inters(AugmentationDotInter.class);

        DotLoop:
        for (Inter inter : dots) {
            final AugmentationDotInter dot = (AugmentationDotInter) inter;

            // Look for a target head or rest
            if (sig.hasRelation(dot, AugmentationRelation.class)) {
                continue;
            }

            // Look for a target dot on left side
            final int dotCenterX = dot.getCenter().x;

            for (Relation rel : sig.getRelations(dot, DoubleDotRelation.class)) {
                Inter opposite = sig.getOppositeInter(dot, rel);

                if (opposite.getCenter().x < dotCenterX) {
                    continue DotLoop;
                }
            }

            if (dot.isVip()) {
                logger.info("VIP deleting {} lacking target", dot);
            }

            dot.remove();
            modifs++;
        }

        return modifs;
    }

    //--------------------//
    // checkAugmentedDots //
    //--------------------//
    /**
     * Perform checks on augmented dots (double dots).
     *
     * @return the count of modifications done
     */
    private int checkAugmentedDots ()
    {
        logger.debug("S#{} checkAugmentedDots", system.getId());

        int modifs = 0;
        List<Inter> entities = sig.inters(AugmentationDotInter.class);

        for (Inter entity : entities) {
            Set<Relation> rels = sig.getRelations(entity, DoubleDotRelation.class);

            if (rels.size() > 1) {
                modifs += reduceAugmentations(rels);

                if (entity.isVip()) {
                    logger.info("VIP reduced augmentations for {}", entity);
                }
            }
        }

        return modifs;
    }

    //---------------------//
    // checkAugmentedHeads //
    //---------------------//
    /**
     * Perform checks on augmented heads.
     * <p>
     * Here we work headChord by headChord.
     *
     * @return the count of modifications done
     */
    private int checkAugmentedHeads ()
    {
        logger.debug("S#{} checkAugmentedHeads", system.getId());

        int modifs = 0;
        final List<Inter> headChords = sig.inters(HeadChordInter.class);

        for (Inter hc : headChords) {
            final HeadChordInter chord = (HeadChordInter) hc;

            // Heads, ordered top down
            final List<? extends Inter> heads = EnsembleHelper.getMembers(
                    chord,
                    Inters.byCenterOrdinate);

            for (Inter entity : heads) {
                final Set<Relation> rels = sig.getRelations(entity, AugmentationRelation.class);

                if (rels.size() > 1) {
                    modifs += reduceHeadAugmentations((HeadInter) entity, rels);

                    if (entity.isVip()) {
                        logger.info("VIP reduced augmentations for {}", entity);
                    }
                }
            }
        }

        return modifs;
    }

    //---------------------//
    // checkAugmentedRests //
    //---------------------//
    /**
     * Perform checks on augmented rests.
     *
     * @return the count of modifications done
     */
    private int checkAugmentedRests ()
    {
        logger.debug("S#{} checkAugmentedRests", system.getId());

        int modifs = 0;
        List<Inter> entities = sig.inters(RestInter.class);

        for (Inter entity : entities) {
            Set<Relation> rels = sig.getRelations(entity, AugmentationRelation.class);

            if (rels.size() > 1) {
                modifs += reduceAugmentations(rels);

                if (entity.isVip()) {
                    logger.info("VIP reduced augmentations for {}", entity);
                }
            }
        }

        return modifs;
    }

    //-------------------------//
    // checkBeamsHaveBothStems //
    //-------------------------//
    /**
     * Perform checks on beams.
     * <p>
     * A beam lacking a stem on one end only is kept when it carries enough stems.
     *
     * @return the count of modifications done
     */
    private int checkBeamsHaveBothStems ()
    {
        logger.debug("S#{} checkBeamsHaveBothStems", system.getId());

        int modifs = 0;
        final List<Inter> beams = sig.inters(BeamInter.class);

        for (Inter inter : beams) {
            final BeamInter beam = (BeamInter) inter;

            if (((beam.getStemOn(BeamPortion.LEFT) != null) || (beam.getStemOn(BeamPortion.RIGHT)
                    != null)) && beam.canLackOneEndStem()) {
                continue;
            }

            for (BeamPortion portion : new BeamPortion[] { BeamPortion.LEFT, BeamPortion.RIGHT }) {
                if (beam.getStemOn(portion) == null) {
                    if (beam.isVip()) {
                        logger.info("VIP deleting {} lacking stem on {}", beam, portion);
                    }

                    beam.remove();
                    modifs++;

                    break;
                }
            }
        }

        return modifs;
    }

    //-------------------//
    // checkDoubleAlters //
    //-------------------//
    /**
     * Perform checks on double alterations (double sharp or double flat).
     * They need a note head nearby.
     *
     * @return the count of modifications done
     */
    private int checkDoubleAlters ()
    {
        logger.debug("S#{} checkDoubleAlters", system.getId());

        int modifs = 0;
        final List<Inter> doubles = sig.inters(
                Arrays.asList(Shape.DOUBLE_FLAT, Shape.DOUBLE_SHARP));

        for (Inter inter : doubles) {
            final AlterInter alter = (AlterInter) inter;

            // Check whether the double-alter is connected to a note head
            if (!sig.hasRelation(alter, AlterHeadRelation.class)) {
                if (alter.isVip()) {
                    logger.info("VIP deleting {} lacking note head", alter);
                }

                alter.remove();
                modifs++;
            }
        }

        return modifs;
    }

    //------------//
    // checkHeads //
    //------------//
    /**
     * Perform checks on heads.
     *
     * @return the count of modifications done
     */
    private int checkHeads ()
    {
        logger.debug("S#{} checkHeads (headHasStem + checkHeadSide)", system.getId());

        int modifs = 0;
        final List<Inter> heads = sig.inters(ShapeSet.StemHeads);

        for (Inter head : heads) {
            if (head.isVip()) {
                logger.info("VIP checkheads for {}", head);
            }

            // Check if the head has a stem relation
            if (!headHasStem(head) && !relinkDrawnHead((HeadInter) head)) {
                head.remove();
                modifs++;

                continue;
            }

            // Check head location relative to stem
            modifs += checkHeadSide(head);
        }

        return modifs;
    }

    //-----------------//
    // relinkDrawnHead //
    //-----------------//
    /**
     * Try to link a head drawn by the PDF, which lost its stem, to the stem of its chord.
     * <p>
     * A stem may be read several times, each time with some of the heads of its chord. Only one is
     * kept in the end, and the heads linked to the other ones were lost (Beethoven's Sonate
     * pathetique, page 5). This is done only once for a given head.
     *
     * @param head the head with no stem
     * @return true if linked
     */
    private boolean relinkDrawnHead (HeadInter head)
    {
        if (relinkedHeads.contains(head) || !VectorChecker.isDrawn(head)) {
            return false;
        }

        final Point center = head.getCenter();
        final Rectangle box = head.getBounds();
        box.grow(scale.toPixels(constants.relinkMarginX), 0);

        final double minDy = scale.toPixelsDouble(constants.minRelinkDy);
        StemInter bestStem = null;
        HeadStemRelation bestRel = null;

        for (Inter inter : sig.inters(StemInter.class)) {
            final StemInter stem = (StemInter) inter;

            if (stem.isRemoved() || !stem.getBounds().intersects(box) || ((bestStem != null)
                    && (stem.getGrade() <= bestStem.getGrade()))) {
                continue;
            }

            final Line2D median = stem.getMedian();
            final VerticalSide toTail = ((center.y - median.getY1()) > (median.getY2() - center.y))
                    ? VerticalSide.TOP
                    : VerticalSide.BOTTOM;
            final HeadStemRelation rel = HeadStemRelation.checkRelation(
                    head,
                    median,
                    null,
                    toTail,
                    scale,
                    system.getProfile());

            if ((rel != null) && hasRoomFor(stem, head, rel.getHeadSide(), minDy)) {
                bestStem = stem;
                bestRel = rel;
            }
        }

        if (bestStem == null) {
            return false;
        }

        if (head.isVip()) {
            logger.info("VIP {} drawn by the PDF, linked again to {}", head, bestStem);
        }

        // With no link between them, a head and the stem that touches it exclude each other
        Relation exclusion;

        while ((exclusion = sig.getExclusion(head, bestStem)) != null) {
            sig.removeEdge(exclusion);
        }

        bestRel.setConsistency(head, bestStem);
        sig.addEdge(head, bestStem, bestRel);
        relinkedHeads.add(head);

        return true;
    }

    //------------//
    // hasRoomFor //
    //------------//
    /**
     * Report whether a stem belongs to a chord where the provided head is missing.
     *
     * @param stem  the stem to check
     * @param head  the head with no stem
     * @param side  the side of the head where the stem would be
     * @param minDy minimum ordinate distance to another head on the same side of the stem
     * @return true if so
     */
    private boolean hasRoomFor (StemInter stem,
                                HeadInter head,
                                HorizontalSide side,
                                double minDy)
    {
        final int dir = stem.computeDirection();

        if (dir == 0) {
            return false;
        }

        final boolean normal = (dir > 0) ? (side == LEFT) : (side == RIGHT);
        boolean sameShape = false;
        boolean across = false;

        for (Relation relation : sig.getRelations(stem, HeadStemRelation.class)) {
            final HeadInter other = (HeadInter) sig.getOppositeInter(stem, relation);
            final int dy = Math.abs(other.getCenter().y - head.getCenter().y);

            if (((HeadStemRelation) relation).getHeadSide() != side) {
                across |= dy < minDy; // A second
            } else if (dy < minDy) {
                return false; // Its place is taken
            }

            sameShape |= ((other.getShape() == head.getShape()) && VectorChecker.isDrawn(other))
                    || areDrawnApart(other, head);
        }

        return sameShape && (normal || across);
    }

    //---------------//
    // checkHeadSide //
    //---------------//
    /**
     * If head is on the wrong side of the stem, check if there is a head on the other
     * side, located one or two step(s) further.
     * <p>
     * If the side is wrong and there is no head on the other side, simply remove this head-stem
     * relation.
     * TODO: If head and stem really overlap, insert exclusion between them.
     *
     * @param head the head inter (black or void)
     * @return the number of modifications done
     */
    private int checkHeadSide (Inter head)
    {
        if (head.isVip()) {
            logger.info("VIP checkHeadSide for {}", head);
        }

        int modifs = 0;

        // Check all connected stems
        Set<Relation> stemRels = sig.getRelations(head, HeadStemRelation.class);

        RelsLoop:
        for (Relation relation : stemRels) {
            HeadStemRelation rel = (HeadStemRelation) relation;
            StemInter stem = (StemInter) sig.getEdgeTarget(rel);

            // What is the stem direction? (up: dir < 0, down: dir > 0, unknown: 0)
            int dir = stem.computeDirection();

            if (dir == 0) {
                if (stem.isVip()) {
                    logger.info("VIP deleting {} with no correct head on either end", stem);
                }

                stem.remove();
                modifs++;

                continue;
            }

            // Side is normal?
            HorizontalSide headSide = rel.getHeadSide();

            if (((headSide == LEFT) && (dir > 0)) || ((headSide == RIGHT) && (dir < 0))) {
                continue; // It's OK
            }

            // Pitch of the note head
            // Beware for merged grand staff of pitches in the gutter between the two staves
            final Staff staff = head.getStaff();
            final int pitch = ((AbstractPitchedInter) head).getIntegerPitch();

            // Target side and target pitches of other head
            // Look for presence of head on other side with target pitches
            HorizontalSide targetSide = headSide.opposite();

            for (int targetPitch = pitch - 1; targetPitch <= (pitch + 1); targetPitch++) {
                if (lookupHead(stem, targetSide, targetPitch, staff) != null) {
                    continue RelsLoop; // OK
                }
            }

            // We have a bad head+stem couple, so let's remove the relationship
            if (head.isVip()) {
                logger.info("VIP wrong side for {} on {}", head, stem);
            }

            sig.removeEdge(rel);

            // Should we insert an exclusion between head inter and stem inter?
            if (rel.isInvading()) {
                if (stem.isVip() || head.isVip()) {
                    logger.info("VIP invasion between {} & {}", head, stem);
                }

                sig.insertExclusion(head, stem, Exclusion.ExclusionCause.OVERLAP);
            }

            modifs++;
        }

        return modifs;
    }

    //--------------------//
    // checkHooksHaveStem //
    //--------------------//
    /**
     * Perform checks on hooks that must have a stem relation on one horizontal side.
     *
     * @return the count of modifications done
     */
    private int checkHooksHaveStem ()
    {
        logger.debug("S#{} checkHooksHaveStem", system.getId());

        int modifs = 0;
        final List<Inter> inters = sig.inters(BeamHookInter.class);

        for (Inter inter : inters) {
            BeamPortion sidePortion = null;

            for (Relation rel : sig.getRelations(inter, BeamStemRelation.class)) {
                final BeamStemRelation bsRel = (BeamStemRelation) rel;
                final BeamPortion portion = bsRel.getBeamPortion();

                if (portion != BeamPortion.CENTER) {
                    sidePortion = portion;
                }
            }

            if (sidePortion == null) {
                if (inter.isVip()) {
                    logger.info("VIP no side stem for {}", inter);
                }

                inter.remove();
                modifs++;
            }
        }

        return modifs;
    }

    //---------------------//
    // checkIsolatedAlters //
    //---------------------//
    /**
     * Perform checks on isolated alterations.
     * <p>
     * An isolated (not head-related) alter should be allowed only in some cases:
     * <ul>
     * <li>turn sign
     * <li>part of stand-alone key signature
     * <li>key signature cancel in cautionary measure
     * </ul>
     * They are discarded if there is no relation with a nearby head (or ).
     * TODO: rework this when stand-alone key signatures are supported.
     *
     * @return the count of modifications done
     */
    private int checkIsolatedAlters ()
    {
        logger.debug("S#{} checkIsolatedAlters", system.getId());

        int modifs = 0;
        final List<Inter> alters = sig.inters(ShapeSet.Accidentals.getShapes());

        for (Inter inter : alters) {
            if (inter instanceof KeyAlterInter) {
                continue; // Don't consider alters within a key-sig
            }

            final AlterInter alter = (AlterInter) inter;

            // Connected to a note head?
            if (sig.hasRelation(alter, AlterHeadRelation.class)) {
                continue;
            }

            // Within a cautionary measure?
            Point center = inter.getCenter();
            Staff staff = alter.getStaff();

            if (staff == null) {
                List<Staff> stavesAround = system.getStavesAround(center); // 1 or 2 staves
                staff = stavesAround.get(0);
            }

            Part part = staff.getPart();
            Measure measure = part.getMeasureAt(center);

            if ((measure != null) //
                    && (measure == part.getLastMeasure()) //
                    && (measure.getPartBarlineOn(HorizontalSide.RIGHT) == null)) {
                // Empty measure?
                // Measure width?
                continue;
            }

            if (alter.isVip()) {
                logger.info("VIP deleting isolated {}", alter);
            }

            alter.remove();
            modifs++;
        }

        return modifs;
    }

    //--------------//
    // checkLedgers //
    //--------------//
    /**
     * Perform checks on ledger.
     *
     * @return the count of modifications done
     */
    private int checkLedgers ()
    {
        final int fixedLedgers = fixAllSharedLedgers();

        logger.debug("S#{} checkLedgers", system.getId());

        // All system note heads, sorted by abscissa
        final List<Inter> allHeads = sig.inters(ShapeSet.Heads);
        Collections.sort(allHeads, Inters.byAbscissa);

        int removedLedgers = 0;
        boolean modified;

        do {
            modified = false;

            for (Staff staff : system.getStaves()) {
                if (staff.isTablature()) {
                    continue;
                }

                SortedMap<Integer, List<LedgerInter>> map = staff.getLedgerMap();

                // Need a read-only copy to avoid concurrent modifications
                final List<Entry<Integer, List<LedgerInter>>> staffLedgers //
                        = new ArrayList<>(map.entrySet());

                for (Entry<Integer, List<LedgerInter>> entry : staffLedgers) {
                    final int index = entry.getKey();

                    // Need a list copy to avoid concurrent modifications
                    final List<LedgerInter> lineLedgers = new ArrayList<>(entry.getValue());

                    for (LedgerInter ledger : lineLedgers) {
                        if (!ledger.isRemoved() //
                                && !ledgerHasHeadOrLedger(staff, index, ledger, allHeads)) {
                            if (ledger.isVip()) {
                                logger.info("VIP deleting orphan ledger {}", ledger);
                            }

                            ledger.remove();
                            removedLedgers++;
                            modified = true;
                        }
                    }
                }
            }
        } while (modified);

        return fixedLedgers + removedLedgers;
    }

    //--------------------//
    // checkMeasureCounts //
    //--------------------//
    /**
     * Check all measure counts are linked to multiple-rest or measure repeat sign.
     *
     * @return the count of modifications done
     */
    private int checkMeasureCounts ()
    {
        logger.debug("S#{} checkMeasureCounts", system.getId());

        int modifs = 0;
        final List<Inter> inters = sig.inters(MeasureCountInter.class);

        for (Inter inter : inters) {
            if (!sig.hasRelation(
                    inter,
                    MultipleRestCountRelation.class,
                    MeasureRepeatCountRelation.class)) {
                if (inter.isVip()) {
                    logger.info("VIP no link for {}", inter);
                }

                inter.remove();
                modifs++;
            }
        }

        return modifs;
    }

    //-------------//
    // checkRomans //
    //-------------//
    /**
     * Check overlapping roman digits and delete the shorter.
     */
    private int checkRomans ()
    {
        int modifs = 0;
        final List<Inter> inters = sig.inters(ShapeSet.Romans.getShapes());
        final List<FretInter> romans = new ArrayList<>();
        for (Inter inter : inters) {
            romans.add((FretInter) inter);
        }

        Collections.sort(romans, FretInter.byDecreasingLength);

        for (int i = 0; i < romans.size(); i++) {
            final FretInter f1 = romans.get(i);
            final Rectangle r1 = f1.getBounds();
            final int lg1 = f1.getSymbolString().length();

            for (int j = i + 1; j < romans.size(); j++) {
                final FretInter f2 = romans.get(j);
                final Rectangle r2 = f2.getBounds();

                if (r1.intersects(r2)) {
                    final int lg2 = f2.getSymbolString().length();

                    if (lg1 > lg2) {
                        f2.remove();
                        romans.remove(f2);
                        modifs++;
                    }
                }
            }
        }

        return modifs;
    }

    //-------------------//
    // checkSlurOnTuplet //
    //-------------------//
    /**
     * Detect and remove a small slur around a tuplet sign.
     *
     * @return the slurs removed
     */
    private Set<Inter> checkSlurOnTuplet ()
    {
        logger.debug("S#{} checkSlurOnTuplet", system.getId());

        Set<Inter> deleted = new LinkedHashSet<>();
        final int maxSlurWidth = scale.toPixels(constants.maxTupletSlurWidth);
        final List<Inter> slurs = sig.inters(
                (Inter inter) -> !inter.isRemoved() && (inter instanceof SlurInter) && (inter
                        .getBounds().width <= maxSlurWidth));

        final List<Inter> tuplets = sig.inters(
                (Inter inter) -> !inter.isRemoved() && !inter.isImplicit()
                        && (inter instanceof TupletInter) && (inter.isContextuallyGood()));

        for (Inter slurInter : slurs) {
            final SlurInter slur = (SlurInter) slurInter;

            // Look for a tuplet sign embraced
            final int above = slur.isAbove() ? 1 : (-1);
            Rectangle box = slur.getBounds();
            box.translate(0, above * box.height);

            for (Inter tuplet : tuplets) {
                if (box.intersects(tuplet.getBounds())) {
                    if (slur.isVip()) {
                        logger.info("VIP deleting tuplet-slur {}", slur);
                    }

                    slur.remove();
                    deleted.add(slur);

                    break;
                }
            }
        }

        return deleted;
    }

    //-----------------------//
    // splitStemsOfTwoVoices //
    //-----------------------//
    /**
     * Split a stem read across the stems of two voices.
     * <p>
     * When two voices are a second apart or in unison, the stem of the higher note goes up on its right side and
     * the stem of the lower note goes down on its left side. They are nearly aligned, and read as
     * a single long stem, which cost the lower note its stem (Chopin's Ballade op. 23, page 1),
     * even if that note had a stem of its own (page 8).
     * <p>
     * Such a stem has its heads in its middle, which no single stem has. Only the heads drawn by the
     * PDF are trusted for this.
     *
     * @return the count of modifications done
     */
    private int splitStemsOfTwoVoices ()
    {
        final double minTail = scale.toPixelsDouble(constants.minVoiceTail);
        int modifs = 0;

        for (Inter inter : sig.inters(StemInter.class)) {
            final StemInter stem = (StemInter) inter;
            final Rectangle box = stem.getBounds();

            if (inter.isRemoved() || (inter.getGlyph() == null) || (box.height < (2 * minTail))) {
                continue;
            }

            final List<Inter> upHeads = new ArrayList<>(); // Heads with this stem on right
            final List<Inter> downHeads = new ArrayList<>(); // Heads with this stem on left
            int top = Integer.MAX_VALUE;
            int bottom = Integer.MIN_VALUE;

            for (Relation rel : sig.getRelations(inter, HeadStemRelation.class)) {
                final Inter head = sig.getOppositeInter(inter, rel);

                if (VectorChecker.isDrawn(head)) {
                    (((HeadStemRelation) rel).getHeadSide() == RIGHT ? upHeads : downHeads).add(
                            head);
                    top = Math.min(top, head.getCenter().y);
                    bottom = Math.max(bottom, head.getCenter().y);
                }
            }

            if ((upHeads.isEmpty() && downHeads.isEmpty()) || ((top - box.y) < minTail) || (((box.y
                    + box.height) - bottom) < minTail)) {
                continue;
            }

            // The other voice may have its own stem, which covers the rest of this one
            final boolean upOnly = downHeads.isEmpty();
            final boolean downOnly = upHeads.isEmpty();

            if (upOnly) {
                downHeads.addAll(headsOfHalfStem(stem, bottom, 1));
            } else if (downOnly) {
                upHeads.addAll(headsOfHalfStem(stem, top, -1));
            }

            if (upHeads.isEmpty() || downHeads.isEmpty()) {
                continue;
            }

            final int upEnd = upHeads.stream().mapToInt(h -> h.getCenter().y).max().getAsInt();
            final int downEnd = downHeads.stream().mapToInt(h -> h.getCenter().y).min().getAsInt();

            if (upEnd > (downEnd + (scale.getInterline() / 4))) {
                continue; // The heads of the two voices are intermixed
            }

            if (!downOnly) {
                extractHalfStem(stem, true, box.y, upEnd, upHeads, downHeads);
            }

            if (!upOnly) {
                extractHalfStem(stem, false, downEnd, (box.y + box.height) - 1, downHeads, upHeads);
            }

            if (stem.isVip()) {
                logger.info("VIP {} split between two voices", stem);
            }

            stem.remove();
            modifs++;
        }

        return modifs;
    }

    //-----------------//
    // headsOfHalfStem //
    //-----------------//
    /**
     * Report the heads drawn by the PDF on another stem which covers what a long stem has beyond
     * its own heads.
     *
     * @param stem the long stem
     * @param y    ordinate of the last head of the long stem in the direction
     * @param dir  the direction: -1 for up, 1 for down
     * @return the heads found, perhaps none
     */
    private List<Inter> headsOfHalfStem (StemInter stem,
                                         int y,
                                         int dir)
    {
        final int margin = scale.getInterline() / 2;
        final Rectangle box = stem.getBounds();
        final int stemEnd = (dir > 0) ? (box.y + box.height) : box.y;
        final List<Inter> heads = new ArrayList<>();

        for (Inter other : sig.inters(StemInter.class)) {
            final Rectangle half = other.getBounds();

            if ((other == stem) || other.isRemoved() || !half.intersects(box)) {
                continue;
            }

            final int start = (dir > 0) ? half.y : (half.y + half.height);
            final int end = (dir > 0) ? (half.y + half.height) : half.y;

            if (((dir * (y - start)) > margin) || (Math.abs(end - stemEnd) > margin)) {
                continue;
            }

            for (Relation rel : sig.getRelations(other, HeadStemRelation.class)) {
                final Inter head = sig.getOppositeInter(other, rel);

                if ((((HeadStemRelation) rel).getHeadSide() == ((dir > 0) ? LEFT : RIGHT))
                        && VectorChecker.isDrawn(head)) {
                    heads.add(head);
                }
            }
        }

        return heads;
    }

    //-----------------//
    // extractHalfStem //
    //-----------------//
    /**
     * Give the heads of one voice their part of a stem read across two voices.
     *
     * @param stem   the long stem
     * @param up     true for the voice with its stem up
     * @param y1     top ordinate of the part
     * @param y2     bottom ordinate of the part
     * @param heads  the heads of this voice
     * @param others the heads of the other voice
     */
    private void extractHalfStem (StemInter stem,
                                  boolean up,
                                  int y1,
                                  int y2,
                                  List<Inter> heads,
                                  List<Inter> others)
    {
        final StemInter half = stem.extractSubStem(y1, y2);

        for (Inter head : heads) {
            final Relation rel = sig.getRelation(head, stem, HeadStemRelation.class);

            // Any other stem of this head is another reading of the same one
            for (Relation old : new ArrayList<>(sig.getRelations(head, HeadStemRelation.class))) {
                if ((old != rel) && (((HeadStemRelation) old)
                        .getHeadSide() == ((HeadStemRelation) rel).getHeadSide())) {
                    final Inter oldStem = sig.getOppositeInter(head, old);

                    if (oldStem.getBounds().intersects(half.getBounds())) {
                        sig.insertExclusion(oldStem, half, OVERLAP);
                    }
                }
            }

            final HeadStemRelation halfRel = HeadStemRelation.checkRelation(
                    (HeadInter) head,
                    half.getMedian(),
                    null,
                    up ? VerticalSide.TOP : VerticalSide.BOTTOM,
                    scale,
                    system.getProfile());
            sig.addEdge(head, half, (halfRel != null) ? halfRel : rel.duplicate());
        }

        for (Inter other : others) {
            sig.addEdge(other, half, new NoExclusion());
        }

        final int margin = scale.getInterline();

        for (Relation rel : new ArrayList<>(sig.getRelations(stem, BeamStemRelation.class))) {
            final Inter beam = sig.getOppositeInter(stem, rel);
            final double y = LineUtil.yAtX(
                    ((AbstractBeamInter) beam).getMedian(),
                    stem.getCenter().x);

            if ((y1 <= (y + margin)) && (y <= (y2 + margin))) {
                sig.addEdge(beam, half, rel.duplicate());
            }
        }
    }

    //----------------------//
    // checkStemEndingHeads //
    //----------------------//
    /**
     * Perform checks on correct side for ending heads of stems.
     *
     * @return the count of modifications done
     */
    private int checkStemEndingHeads ()
    {
        logger.debug("S#{} checkStemEndingHeads (pruneStemHeads)", system.getId());

        int modifs = 0;
        final List<Inter> stems = sig.inters(Shape.STEM);

        for (Inter inter : stems) {
            final StemInter stem = (StemInter) inter;

            // Cut links to ending heads on wrong stem side
            if (pruneStemHeads(stem)) {
                modifs++;
            }
        }

        return modifs;
    }

    //------------//
    // checkStems //
    //------------//
    /**
     * Perform checks on stems.
     *
     * @return the count of modifications done
     */
    private int checkStems ()
    {
        logger.debug("S#{} checkStems (stemHasHeads + stemHasSingleHeadEnd)", system.getId());

        int modifs = 0;
        final List<Inter> stems = sig.inters(Shape.STEM);

        for (Inter inter : stems) {
            final StemInter stem = (StemInter) inter;

            if (stem.isVip()) {
                logger.info("VIP checkStem {}", stem);
            }

            if (stem.getHeads().isEmpty()) {
                if (stem.isVip()) {
                    logger.info("VIP deleting stem lacking heads {}", stem);
                }

                stem.remove();
                modifs++;

                continue;
            }

            if (!smallStemHasTail(stem)) {
                if (stem.isVip()) {
                    logger.info("VIP deleting stem of small heads lacking tail {}", stem);
                }

                stem.remove();
                modifs++;

                continue;
            }

            //
            //            if (!stemHasHeadAtEnd(stem)) {
            //                if (stem.isVip()) {
            //                    logger.info("VIP deleting stem lacking starting head {}", stem);
            //                }
            //
            //                stem.remove();
            //                modifs++;
            //
            //                continue;
            //            }
            //
            if (!stemHasSingleHeadEnd(stem)) {
                modifs++;
            }
        }

        return modifs;
    }

    //------------------//
    // checkTimeNumbers //
    //------------------//
    /**
     * Perform checks on time numbers.
     *
     * @return the count of modifications done
     */
    private int checkTimeNumbers ()
    {
        logger.debug("S#{} checkTimeNumbers", system.getId());

        int modifs = 0;
        final List<Inter> numbers = sig.inters(TimeNumberInter.class);

        for (Inter inter : numbers) {
            final TimeNumberInter number = (TimeNumberInter) inter;

            // Check this number has a sibling number
            if (!sig.hasRelation(number, TimeTopBottomRelation.class)) {
                if (number.isVip()) {
                    logger.info("VIP deleting time number lacking sibling {}", number);
                }

                number.remove();
                modifs++;
            }
        }

        return modifs;
    }

    //---------------------//
    // checkTimeSignatures //
    //---------------------//
    /**
     * Perform checks on time signatures.
     * <p>
     * Check there is no note between measure start and time signature, otherwise insert exclusion.
     */
    private void checkTimeSignatures ()
    {
        logger.debug("S#{} checkTimeSignatures", system.getId());

        List<Inter> systemNotes = sig.inters(AbstractNoteInter.class);

        if (systemNotes.isEmpty()) {
            return;
        }

        final List<Inter> systemTimes = sig.inters(AbstractTimeInter.class);
        Collections.sort(systemNotes, Inters.byAbscissa);

        for (Staff staff : system.getStaves()) {
            if (staff.isTablature()) {
                continue;
            }

            List<Inter> staffTimes = Inters.inters(systemTimes, staff);

            if (staffTimes.isEmpty()) {
                continue;
            }

            List<Inter> notes = Inters.inters(systemNotes, staff);

            for (Inter inter : staffTimes) {
                AbstractTimeInter timeSig = (AbstractTimeInter) inter;

                // Position WRT Notes in staff
                int notePrev = -2 - Collections.binarySearch(notes, timeSig, Inters.byAbscissa);

                if (notePrev != -1) {
                    // Position WRT Bars in staff
                    List<BarlineInter> bars = staff.getBarlines();
                    int barPrev = -2 - Collections.binarySearch(bars, timeSig, Inters.byAbscissa);
                    int xMin = (barPrev != -1) ? bars.get(barPrev).getCenter().x : 0;

                    for (int i = notePrev; i >= 0; i--) {
                        Inter note = notes.get(i);

                        if (note.getCenter().x < xMin) {
                            break;
                        }

                        if (timeSig.isVip() || note.isVip()) {
                            logger.info("VIP {} preceding {}", note, timeSig);
                        }

                        sig.insertExclusion(note, timeSig, INCOMPATIBLE);
                    }
                }
            }
        }
    }

    //-----------------------//
    // contextualizeAndPurge //
    //-----------------------//
    /**
     * Update the contextual grade of each Inter in SIG, and remove the weak ones if so
     * desired.
     *
     * @return the set of inters removed
     */
    private Set<Inter> contextualizeAndPurge ()
    {
        sig.contextualize();

        if (purgeWeaks) {
            return sig.deleteWeakInters();
        }

        return Collections.emptySet();
    }

    //-------------------//
    // detectAlterPieces //
    //-------------------//
    /**
     * Make the poor hollow heads read on the bowl of an accidental give way to it, when a staff
     * line cut the accidental so short that their cores do not overlap.
     * <p>
     * Make the augmentation dots read within an accidental give way to it as well: on a scan, the
     * end of a stroke cut off by a staff line or a ledger is read as a dot (Liszt's second
     * Ballade, bar 272: the tail of a natural made the head before it a dotted sixteenth).
     *
     * @param inters the inters to check, sorted by abscissa
     */
    private void detectAlterPieces (List<Inter> inters)
    {
        for (Inter inter : inters) {
            if (!(inter instanceof AlterInter alter) || alter.isRemoved()) {
                continue;
            }

            for (Inter other : inters) {
                if (other.isRemoved() || (other.getGrade() <= 0)) {
                    continue;
                }

                if (((other instanceof HeadInter) && isAlterPiece(other, alter) && !(alter
                        .overlaps(other) && other.overlaps(alter)))
                        || ((other instanceof AugmentationDotInter) && isAlterDot(other, alter))) {
                    logger.debug("{} takes {} as a piece of it", alter, other);
                    other.decrease(1.0);
                }
            }
        }
    }

    //----------------------//
    // detectArpeggioPieces //
    //----------------------//
    /**
     * Make what the wiggle of an arpeggio is misread as give way to it: a hollow head of poor
     * own grade on its top, the stem its line makes, and their chord.
     * <p>
     * Otherwise the stem, supported by its head, wins over the arpeggio and a false note is
     * played before the chord (Liszt's fourth Consolation bar 2 on a scan).
     */
    private void detectArpeggioPieces ()
    {
        for (Inter inter : sig.inters(ArpeggiatoInter.class)) {
            if (inter.isRemoved()
                    || (inter.getGrade() < constants.minArpeggioPieceGrade.getValue())) {
                continue;
            }

            final Rectangle box = inter.getBounds();
            final Set<Inter> pieces = new LinkedHashSet<>();

            for (Inter h : sig.inters(HeadInter.class)) {
                if (!h.isRemoved() && isArpeggioPiece((HeadInter) h, box)) {
                    pieces.add(h);
                }
            }

            if (pieces.isEmpty()) {
                continue;
            }

            final Rectangle wide = new Rectangle(box);
            wide.grow(constants.arpeggioPieceMargin.getValue(),
                    constants.arpeggioPieceMargin.getValue());

            for (Inter piece : new ArrayList<>(pieces)) {
                final HeadInter head = (HeadInter) piece;

                for (StemInter stem : head.getStems()) {
                    if (wide.contains(stem.getBounds()) && pieces.containsAll(stem.getHeads())) {
                        pieces.add(stem);
                    }
                }

                final HeadChordInter chord = head.getChord();

                if ((chord != null) && pieces.containsAll(chord.getNotes())) {
                    pieces.add(chord);
                }
            }

            for (Inter piece : pieces) {
                logger.debug("{} takes {} as a piece of it", inter, piece);
                piece.decrease(1.0);
            }
        }
    }

    //-----------------//
    // isArpeggioPiece //
    //-----------------//
    /**
     * Report whether the head is a hollow head of poor own grade that starts on the wiggle of
     * an arpeggio, within its height.
     *
     * @param head the head to check
     * @param box  the arpeggio bounds
     * @return true if so
     */
    private static boolean isArpeggioPiece (HeadInter head,
                                            Rectangle box)
    {
        if ((head.getShape() != Shape.NOTEHEAD_VOID) || (head.getGrade() <= 0)
                || (head.getGrade() >= constants.maxArpeggioPieceHeadGrade.getValue())) {
            return false;
        }

        final Rectangle hb = head.getBounds();
        final int margin = constants.arpeggioPieceMargin.getValue();
        final double cy = hb.getCenterY();

        return (hb.x >= (box.x - margin)) && (hb.x <= (box.x + box.width))
                && (cy >= box.y) && (cy <= (box.y + box.height));
    }

    //----------------//
    // detectOverlaps //
    //----------------//
    /**
     * Detect all cases where 2 Inters actually overlap and, if there is no support
     * relation between them, insert a mutual exclusion.
     * <p>
     * This method is key!
     *
     * @param inters the collection of inters to process (filtered and sorted by abscissa)
     */
    private void detectOverlaps (List<Inter> inters)
    {
        logger.debug("S#{} detectOverlaps", system.getId());
        final double minIou = constants.minIou.getValue();

        NextLeft:
        for (int i = 0, iBreak = inters.size() - 1; i < iBreak; i++) {
            final Inter left = inters.get(i);
            final Rectangle leftBox = left.getBounds();
            final Set<Inter> mirrors = new LinkedHashSet<>();

            if (left instanceof HeadInter) {
                HeadInter headMirror = (HeadInter) left.getMirror();

                if (headMirror != null) {
                    mirrors.add(headMirror);

                    HeadChordInter chordMirror = headMirror.getChord();

                    if (chordMirror != null) {
                        mirrors.add(chordMirror);
                        mirrors.addAll(chordMirror.getNotes());
                    }
                }
            } else if (left instanceof AbstractChordInter) {
                HeadChordInter chordMirror = (HeadChordInter) left.getMirror();

                if (chordMirror != null) {
                    mirrors.add(chordMirror);
                    mirrors.addAll(chordMirror.getNotes());
                }
            }

            final double xMax = leftBox.getMaxX();

            for (Inter right : inters.subList(i + 1, inters.size())) {
                // Mirror entities do not exclude one another
                if (mirrors.contains(right)) {
                    continue;
                }

                // Overlap is accepted in some cases
                if (compatible(left, right) || compatible(right, left)) {
                    continue;
                }

                final Rectangle rightBox = right.getBounds();

                if (GeoUtil.iou(leftBox, rightBox) >= minIou) {
                    // Have a more precise look
                    if (left.isVip() && right.isVip()) {
                        logger.info("VIP check overlap {} vs {}", left, right);
                    }

                    if (left.overlaps(right) && right.overlaps(left)) {
                        // Specific case: Word vs "string" Symbol
                        if (left instanceof WordInter && right instanceof StringSymbolInter) {
                            if (wordMatchesSymbol((WordInter) left, (StringSymbolInter) right)) {
                                left.decrease(0.5);
                            }
                        } else if (left instanceof StringSymbolInter
                                && right instanceof WordInter) {
                            if (wordMatchesSymbol((WordInter) right, (StringSymbolInter) left)) {
                                right.decrease(0.5);
                            }
                        }

                        excludeOverlap(left, right);
                    }
                } else if (rightBox.x > xMax) {
                    break; // Since inters list is sorted by abscissa
                }
            }
        }
    }

    //---------//
    // exclude //
    //---------//
    /**
     * Insert exclusion between (the members of) the 2 sets.
     *
     * @param set1  one set
     * @param set2  the other set
     * @param cause reason for exclusion
     */
    private void exclude (Set<Inter> set1,
                          Set<Inter> set2,
                          Exclusion.ExclusionCause cause)
    {
        for (Inter i1 : set1) {
            for (Inter i2 : set2) {
                sig.insertExclusion(i1, i2, cause);
            }
        }
    }

    //---------//
    // exclude //
    //---------//
    private void excludeOverlap (Inter left,
                                 Inter right)
    {
        // Special overlap case between a stem and a standard-size note head
        if ((left instanceof StemInter && right instanceof HeadInter && !right.getShape()
                .isSmallHead()) || (right instanceof StemInter && left instanceof HeadInter && !left
                        .getShape().isSmallHead())) {
            return;
        }

        // A beam crossed by the stem of another voice (two voices, each with its own beams)
        if (isCrossedByOtherStem(left, right) || isCrossedByOtherStem(right, left)) {
            return;
        }

        // Two stems found for the one stem of a beam, each from its own reading of the head:
        // the stem of the weaker head gives way. Decided on the stems' own grades, the stem of
        // a false head may win, and once that head goes, the real head, stem and beam go too.
        if ((left instanceof StemInter leftStem) && (right instanceof StemInter rightStem)
                && areRivalReadings(leftStem, rightStem)) {
            final double leftHead = bestHeadGrade(leftStem);
            final double rightHead = bestHeadGrade(rightStem);

            if (leftHead < rightHead) {
                left.decrease(1.0);
            } else if (rightHead < leftHead) {
                right.decrease(1.0);
            }
        }

        // A clef recognized on the pixels of a stemless head: an F clef's round top fits a
        // whole-head template, and a head admitted there only thanks to its stem-less boost
        // would otherwise win and take the clef change away. A real whole head never lies
        // within a clef, so the head gives way. A chord of several such heads is real, and a
        // clef read on its pixels is the false one (Museum Master pieces sheet 13: a three-note
        // whole chord and the sharp beside it read as a treble clef).
        if ((left instanceof ClefInter) && isLoneStemLessHead(right)) {
            right.decrease(1.0);
        } else if ((right instanceof ClefInter) && isLoneStemLessHead(left)) {
            left.decrease(1.0);
        }

        // A clef change misread piece by piece: its curl as a hollow head, its line as the stem
        // of that head, its hook as a slur. Each lies within the clef, where no such symbol is
        // printed, so it gives way. Otherwise the slur or stem wins and the clef is lost.
        if ((left instanceof ClefInter leftClef) && isClefPiece(right, leftClef)) {
            right.decrease(1.0);
        } else if ((right instanceof ClefInter rightClef) && isClefPiece(left, rightClef)) {
            left.decrease(1.0);
        }

        // An accidental misread piece by piece: its strokes as poor hollow heads on the stem its
        // vertical stroke makes, its bars as ledgers. Each lies within the accidental, so it
        // gives way (Chopin's Fantaisie-Impromptu bar 8 on a scan: the sharp of a B sharp).
        if ((left instanceof AlterInter leftAlter) && isAlterPiece(right, leftAlter)) {
            right.decrease(1.0);
        } else if ((right instanceof AlterInter rightAlter) && isAlterPiece(left, rightAlter)) {
            left.decrease(1.0);
        }

        // A barline taken as a stem: the bit of an accidental just after it, or of a note
        // just before it, is read as a poor hollow head on the barline. A real head is not that
        // poor, so the stem gives way. Otherwise it wins and the measure is lost. So does the
        // top of a dynamics mark right under it, read as a poor small head (Chopin's first
        // Ballade on a scan, bar 251: the "f" of "fz" under the treble barline, as a .375 head).
        // A weak barline may itself be read along a chord stem: the stem stays.
        if (isGoodBarline(left) && isPoorHeadStem(right)) {
            right.decrease(1.0);
        } else if (isGoodBarline(right) && isPoorHeadStem(left)) {
            left.decrease(1.0);
        }

        // If there is no support between left & right, insert an exclusion
        final SIGraph leftSig = left.getSig();

        if (leftSig.noSupport(left, right)) {
            leftSig.insertExclusion(left, right, OVERLAP);
        }
    }

    //----------------------//
    // isCrossedByOtherStem //
    //----------------------//
    /**
     * Tell whether a beam, linked to stems on both ends, is crossed through by the stem
     * of another voice, which has its own head and its own beam.
     * <p>
     * In a two-voice texture, the stem of an upper voice note, going up to its own beam,
     * may cross the short beam of the lower voice between its two stems.
     *
     * @param one   a beam perhaps
     * @param other a stem perhaps
     * @return true if so
     */
    private boolean isCrossedByOtherStem (Inter one,
                                          Inter other)
    {
        if (!(one instanceof AbstractBeamInter beam) || !(other instanceof StemInter stem)) {
            return false;
        }

        final StemInter leftStem = beam.getStemOn(BeamPortion.LEFT);
        final StemInter rightStem = beam.getStemOn(BeamPortion.RIGHT);

        if ((leftStem == null) || (rightStem == null) || (leftStem == stem)
                || (rightStem == stem)) {
            return false;
        }

        final Set<AbstractBeamInter> stemBeams = stem.getBeams();

        if (stemBeams.isEmpty() || stemBeams.contains(beam) || stem.getHeads().isEmpty()) {
            return false;
        }

        // The stem must lie between the beam stems and pass through the whole beam height
        final Line2D stemLine = stem.getMedian();
        final double x = (stemLine.getX1() + stemLine.getX2()) / 2;
        final Line2D median = beam.getMedian();

        if ((x <= median.getX1()) || (x >= median.getX2())) {
            return false;
        }

        final double yBeam = LineUtil.yAtX(median, x);
        final double margin = (beam.getHeight() / 2) + scale.toPixelsDouble(
                constants.minCrossingStemExtension);
        final double top = Math.min(stemLine.getY1(), stemLine.getY2());
        final double bottom = Math.max(stemLine.getY1(), stemLine.getY2());

        return (top < (yBeam - margin)) && (bottom > (yBeam + margin));
    }

    //------------------//
    // areRivalReadings //
    //------------------//
    /**
     * Tell whether two overlapping stems are rival readings of one beam stem: they share
     * a beam and every head of one excludes every head of the other.
     *
     * @param one   a stem
     * @param other another stem, overlapping the first one
     * @return true if so
     */
    private boolean areRivalReadings (StemInter one,
                                      StemInter other)
    {
        final Set<AbstractBeamInter> beams = new LinkedHashSet<>(one.getBeams());
        beams.retainAll(other.getBeams());

        if (beams.isEmpty()) {
            return false;
        }

        final Set<HeadInter> heads = one.getHeads();
        final Set<HeadInter> otherHeads = other.getHeads();

        if (heads.isEmpty() || otherHeads.isEmpty()) {
            return false;
        }

        for (HeadInter head : heads) {
            for (HeadInter otherHead : otherHeads) {
                if (sig.getExclusion(head, otherHead) == null) {
                    return false;
                }
            }
        }

        return true;
    }

    //---------------//
    // bestHeadGrade //
    //---------------//
    private static double bestHeadGrade (StemInter stem)
    {
        double best = 0;

        for (HeadInter head : stem.getHeads()) {
            best = Math.max(best, head.getBestGrade());
        }

        return best;
    }

    //------------//
    // isAlterDot //
    //------------//
    /**
     * Report whether the augmentation dot is the end of a stroke of the natural or sharp
     * around it, rather than a real dot.
     * <p>
     * Such a dot lies within the accidental, is taller than wide and less than half as wide as
     * the accidental, and the PDF, if any, draws no dot there.
     * Round dots are left alone, since a flat or double sharp candidate is often made of real
     * dots (Beethoven's Sonata Op. 111, where a column of double-dotted notes reads as such).
     *
     * @param dot   the dot to check
     * @param alter the accidental around the dot
     * @return true if so
     */
    private static boolean isAlterDot (Inter dot,
                                       AlterInter alter)
    {
        if (alter.getGrade() < constants.minAlterPieceGrade.getValue()) {
            return false;
        }

        final Shape shape = alter.getShape();

        if ((shape != Shape.NATURAL) && (shape != Shape.SHARP)) {
            return false;
        }

        final Rectangle box = alter.getBounds();
        final Rectangle dotBox = dot.getBounds();

        if ((dotBox.width >= dotBox.height) || ((2 * dotBox.width) >= box.width)) {
            return false;
        }

        box.grow(1, 1);

        return box.contains(dotBox) && !VectorChecker.isDrawn(dot);
    }

    //--------------//
    // isAlterPiece //
    //--------------//
    /**
     * Report whether the inter lies within the accidental and is a hollow head of poor own
     * grade, a chord or stem of such heads only, or a ledger: what the strokes of an accidental
     * can be misread as.
     *
     * @param inter the inter to check
     * @param alter the accidental overlapping the inter
     * @return true if so
     */
    private static boolean isAlterPiece (Inter inter,
                                         AlterInter alter)
    {
        // A poor accidental may be a mere blend of a real note and its neighbors: the weak head
        // of a dotted half with the accent below it (Winter Wind etude bar 8), or with the flat
        // before it (Clair de Lune bar 59)
        if (alter.getGrade() < constants.minAlterPieceGrade.getValue()) {
            return false;
        }

        if (inter instanceof HeadInter) {
            // A staff line may cut the accidental short of the bowl read as a head: the head
            // center within half an interline of it is enough (Pathetique first movement, bar
            // 104 on a scan: the flats of two D flats)
            final Staff staff = alter.getStaff();
            final int margin = (staff != null) ? Math.max(1, staff.getSpecificInterline() / 2) : 1;
            final Rectangle wide = alter.getBounds();
            wide.grow(1, margin);

            return wide.contains(inter.getCenter()) && (inter.getShape() == Shape.NOTEHEAD_VOID)
                    && (inter.getGrade() < constants.maxAlterPieceHeadGrade.getValue());
        }

        final Rectangle box = alter.getBounds();
        box.grow(1, 1);

        if (!box.contains(inter.getBounds())) {
            return false;
        }

        if (inter instanceof LedgerInter) {
            return true;
        }

        final Collection<? extends Inter> heads;

        if (inter instanceof StemInter stem) {
            heads = stem.getHeads();
        } else if (inter instanceof HeadChordInter chord) {
            heads = chord.getNotes();
        } else {
            return false;
        }

        return !heads.isEmpty() && heads.stream().allMatch(h -> isAlterPiece(h, alter));
    }

    //---------------//
    // isGoodBarline //
    //---------------//
    /**
     * Report whether the inter is a barline of a good own grade.
     * <p>
     * Real barlines are graded about .8. A barline candidate read along the stem of a chord, as
     * on Debussy's Clair de lune, page 1, grades much lower.
     *
     * @param inter the inter to check
     * @return true if so
     */
    private static boolean isGoodBarline (Inter inter)
    {
        return ((inter instanceof BarlineInter) || (inter instanceof StaffBarlineInter))
                && (inter.getGrade() >= constants.minBarlineGradeOverStem.getValue());
    }

    //----------------//
    // isPoorHeadStem //
    //----------------//
    /**
     * Report whether the inter is a stem whose heads are all poor, by their own grade.
     * <p>
     * On a scan, a small head is poor below a higher grade: a real one is seldom graded below .5
     * there. On a vector page, real small heads may grade low.
     *
     * @param inter the inter to check
     * @return true if so
     */
    private static boolean isPoorHeadStem (Inter inter)
    {
        if (!(inter instanceof StemInter stem)) {
            return false;
        }

        final Set<HeadInter> heads = stem.getHeads();
        final double maxGrade = constants.maxBarlineStemHeadGrade.getValue();
        final double maxSmallGrade = VectorSymbols.of(stem.getSig().getSystem().getSheet())
                .isEmpty() ? constants.maxBarlineStemSmallHeadGrade.getValue() : maxGrade;

        return !heads.isEmpty() && heads.stream().allMatch(
                h -> h.getGrade() < (h.getShape().isSmallHead() ? maxSmallGrade : maxGrade));
    }

    //-------------//
    // isClefPiece //
    //-------------//
    /**
     * Report whether the inter lies mostly within the clef and is a hollow or small head, a chord or
     * stem of such heads only, or a slur: what the pieces of a clef can be misread as.
     * <p>
     * A slur read on the curl of a clef change may take in a bit of what follows, as the flat
     * next to the treble clef of a left hand of Mozart's Fantasia K. 475: lying mostly within
     * the clef is enough.
     *
     * @param inter the inter to check
     * @param clef  the clef overlapping the inter
     * @return true if so
     */
    private static boolean isClefPiece (Inter inter,
                                        ClefInter clef)
    {
        // Lying mostly within the clef is enough: a head read on the edge of the clef line may
        // stick out of it by a pixel (Debussy's Clair de lune on a scan, bar 24). A poor hollow
        // head may also take in a bit of the note just before the clef, half within it is then
        // enough (Chopin's first Ballade on a scan, bar 55: the curl of a treble clef change
        // read with the right edge of the last eighth note as a hollow head of .35, 60% within).
        final Rectangle box = clef.getBounds();
        final Rectangle bounds = inter.getBounds();
        final Rectangle common = bounds.intersection(box);
        final double minRatio = isPoorHollowHead(inter)
                ? constants.minPoorHeadClefOverlap.getValue()
                : constants.minClefPieceOverlap.getValue();

        if (common.isEmpty() || ((common.width * common.height) < (minRatio * bounds.width
                * bounds.height))) {
            return false;
        }

        if (inter instanceof SlurInter) {
            return true;
        }

        if (inter instanceof HeadInter) {
            return (inter.getShape() == Shape.NOTEHEAD_VOID)
                    || (inter.getShape() == Shape.NOTEHEAD_BLACK_SMALL)
                    || (inter.getShape() == Shape.NOTEHEAD_VOID_SMALL);
        }

        final Collection<? extends Inter> heads;

        if (inter instanceof StemInter stem) {
            heads = stem.getHeads();
        } else if (inter instanceof HeadChordInter chord) {
            heads = chord.getNotes();
        } else {
            return false;
        }

        return !heads.isEmpty() && heads.stream().allMatch(h -> isClefPiece(h, clef));
    }

    //------------------//
    // isPoorHollowHead //
    //------------------//
    private static boolean isPoorHollowHead (Inter inter)
    {
        return (inter instanceof HeadInter) && (inter.getShape() == Shape.NOTEHEAD_VOID)
                && (inter.getGrade() < constants.maxPoorHollowHeadGrade.getValue());
    }

    //--------------------//
    // isLoneStemLessHead //
    //--------------------//
    private static boolean isLoneStemLessHead (Inter inter)
    {
        if (!(inter instanceof HeadInter head) || !ShapeSet.StemLessHeads.contains(head.getShape())) {
            return false;
        }

        final HeadChordInter chord = head.getChord();

        return (chord == null) || (chord.getNotes().size() <= 1);
    }

    //---------------------//
    // fixAllSharedLedgers //
    //---------------------//
    /**
     * Process the pathologic cases where the same ledgers appear in different staves.
     *
     * @return the number of cases fixed
     */
    private int fixAllSharedLedgers ()
    {
        logger.debug("S#{} fixSharedLedgers", system.getId());

        int shareCount = 0;
        final List<Staff> staves = system.getStaves();

        for (int idx = 1; idx < staves.size(); idx++) {
            // Check if ledgers (below) upper staff appear also (above) lower staff
            final Staff upper = staves.get(idx - 1);
            final SortedMap<Integer, List<LedgerInter>> upperMap = upper.getLedgerMap();
            final List<LedgerInter> firstLedgers = upperMap.get(1);
            if (firstLedgers == null || firstLedgers.isEmpty()) {
                continue; // No ledger below upper staff
            }

            final Staff lower = staves.get(idx);
            final SortedMap<Integer, List<LedgerInter>> lowerMap = lower.getLedgerMap();
            final TreeSet<Integer> lowerKeys = new TreeSet<>(lowerMap.keySet());
            if (!lowerKeys.contains(-1)) {
                continue; // No ledger above lower staff
            }

            final List<LedgerInter> lastLedgers = lowerMap.get(lowerKeys.first());
            final List<LedgerInter> sharedLedgers = new ArrayList<>(firstLedgers);
            sharedLedgers.retainAll(lastLedgers);

            if (!sharedLedgers.isEmpty()) {
                logger.info(
                        "Ledgers shared between staves #{} and #{}: {}",
                        upper.getId(),
                        lower.getId(),
                        Inters.ids(sharedLedgers));
                shareCount += sharedLedgers.size();

                for (LedgerInter ledger : sharedLedgers) {
                    fixSharedLedger(ledger, upper, lower);
                }
            }
        }

        return shareCount;
    }

    //-----------------//
    // fixSharedLedger //
    //-----------------//
    /**
     * Fix a shared ledger, found just below the upper staff.
     * <p>
     * We consider the column area of ledgers composed of the provided ledger and of the ledgers
     * aligned below, to retrieve just the best graded note head found there.
     * <p>
     * The chosen owner staff is the one vertically farther from the best note head.
     * If there is not head at all, the whole column of ledgers can be discarded.
     * <p>
     * We then clean up the column area between these two staves (ledgers, heads, stems).
     *
     * @param ledger the shared ledger to fix
     * @param upper  the upper staff
     * @param lower  the lower staff
     */
    private void fixSharedLedger (LedgerInter ledger,
                                  Staff upper,
                                  Staff lower)
    {
        // Define column area based on the provided ledger
        final Point ledgerCenter = ledger.getCenter();
        final int upperY = upper.getLastLine().yAt(ledgerCenter.x);
        final int lowerY = lower.getFirstLine().yAt(ledgerCenter.x);
        final double iRatio = constants.ledgerVerticalMarginRatio.getValue();
        final Rectangle luBox = ledger.getBounds();
        luBox.add(ledgerCenter.x, upperY + (int) Math.rint(upper.getSpecificInterline() * iRatio));
        luBox.add(ledgerCenter.x, lowerY - (int) Math.rint(lower.getSpecificInterline() * iRatio));

        final List<Inter> ledgers = ledger.getSig().inters(
                inter -> inter instanceof LedgerInter && inter.getBounds().intersects(luBox));
        final List<Inter> heads = ledger.getSig().inters(
                inter -> inter instanceof HeadInter && luBox.contains(inter.getCenter()));
        Collections.sort(heads, Inters.byReverseBestGrade);

        logger.info(
                "For {}, luBox:{}, ledgers:{} heads:{}",
                ledger,
                luBox,
                Inters.ids(ledgers),
                Inters.ids(heads));

        if (!heads.isEmpty()) {
            final HeadInter head = (HeadInter) heads.get(0);
            final Point headCenter = head.getCenter();
            final int upperDist = headCenter.y - upperY;
            final int upperDp = (int) Math.rint(upperDist / (0.5 * upper.getSpecificInterline()));
            final int lowerDist = lowerY - headCenter.y;
            final int lowerDp = (int) Math.rint(lowerDist / (0.5 * lower.getSpecificInterline()));
            final Staff owner = (lowerDp > upperDp) ? lower : upper;
            final Staff other = (owner == upper) ? lower : upper;
            logger.info("upperDp: {} lowerDp: {}", upperDp, lowerDp);
            logger.info("Owner: {} other: {}", owner, other);

            ledgers.stream().forEach(inter -> inter.setStaff(owner));
            heads.stream().forEach(inter -> {
                final HeadInter h = (HeadInter) inter;
                if (h.getStaff() != owner) {
                    h.setPitch(null); // To force new pitch computation
                    h.setStaff(owner);
                    owner.addNote(h);
                }

                other.removeNote(h);
            });

            purgeStaffLedgers(other, ledgers);
        } else {
            purgeStaffLedgers(upper, ledgers);
            purgeStaffLedgers(lower, ledgers);
        }
    }

    //-------------------//
    // purgeStaffLedgers //
    //-------------------//
    /**
     * Purge a given staff of the provided ledgers.
     *
     * @param staff    the given staff
     * @param toRemove the ledgers to remove
     */
    private void purgeStaffLedgers (Staff staff,
                                    List<Inter> toRemove)
    {
        for (Iterator<Entry<Integer, List<LedgerInter>>> it = staff.getLedgerMap().entrySet()
                .iterator(); it.hasNext();) {
            final Entry<Integer, List<LedgerInter>> entry = it.next();
            final List<LedgerInter> ledgers = entry.getValue();
            ledgers.removeAll(toRemove);

            if (ledgers.isEmpty()) {
                it.remove();
            }
        }
    }

    //------------------//
    // getHeadersInters //
    //------------------//
    /**
     * Collect inters that belong to staff headers in this system.
     *
     * @return the headers inters
     */
    private List<Inter> getHeadersInters ()
    {
        final List<Inter> inters = new ArrayList<>();
        system.getStaves().forEach(staff -> inters.addAll(staff.getHeaderInters()));
        logger.trace("S#{} headers inters: {}", system.getId(), inters);

        return inters;
    }

    //-------------//
    // headHasStem //
    //-------------//
    /**
     * Check the (stem) head has a link to a stem
     *
     * @param head the head to check
     * @return true if OK
     */
    private boolean headHasStem (Inter head)
    {
        if (head.isVip()) {
            logger.info("VIP checkHeadHasStem for {}", head);
        }

        // Check if the head has a stem relation
        if (!sig.hasRelation(head, HeadStemRelation.class)) {
            if (head.isVip()) {
                logger.info("VIP no stem for {}", head);
            }

            return false;
        }

        return true;
    }

    //--------------//
    // twinRelation //
    //--------------//
    /**
     * Report the link of the stem with the twin of a head it crosses: a head of the other
     * shape, same size and pitch, read at the very same place.
     * <p>
     * The stem of the sixteenths under the first upper eighth of bar 48 of Chopin's Winter Wind
     * lies a pixel inside the black head and right beside its void twin: linked to the void
     * head only, it excluded the black one, which left the eighth as a small head and lost the
     * whole bar.
     * <p>
     * No link is given to a head lying between two heads held one step above and below on the
     * same side of the stem: that is a ghost read across two heads of a chord, and the link
     * would let it exclude both (Winter Wind bar 69). Nor to a head of another duration than
     * the other heads on the stem: it would exclude them and leave the stem with no head at
     * its end (Interstellar Suite bar 50, a quarter on the stem of a dotted half).
     *
     * @param stem the stem
     * @param head the head crossed by the stem and not linked to it
     * @return the relation of its twin with the stem, or null
     */
    private HeadStemRelation twinRelation (StemInter stem,
                                           HeadInter head)
    {
        final Point2D center = head.getCenter2D();
        final double maxDx = scale.toPixelsDouble(constants.maxTwinShift);
        final Shape shape = head.getShape();
        final int pitch = head.getIntegerPitch();
        HeadStemRelation twinRel = null;
        boolean above = false;
        boolean below = false;
        boolean foreign = false;

        for (Relation rel : sig.getRelations(stem, HeadStemRelation.class)) {
            final HeadInter other = (HeadInter) sig.getEdgeSource(rel);

            if ((other == head) || (other.getStaff() != head.getStaff())) {
                continue;
            }

            final Point2D c = other.getCenter2D();
            final boolean sameX = Math.abs(c.getX() - center.getX()) <= maxDx;
            final int dp = other.getIntegerPitch() - pitch;

            if ((dp == 0) && sameX && (other.getShape() != shape)
                    && (other.getShape().isSmallHead() == shape.isSmallHead())
                    && (Math.abs(c.getY() - center.getY()) <= maxDx)) {
                twinRel = (HeadStemRelation) rel;
                continue;
            }

            if (sameX && (dp == -1)) {
                above = true;
            } else if (sameX && (dp == 1)) {
                below = true;
            }

            if (!Objects.equals(other.getShape().getNoteDuration(), shape.getNoteDuration())) {
                foreign = true;
            }
        }

        if ((twinRel == null) || foreign || (above && below)) {
            return null;
        }

        return twinRel;
    }

    //------------------//
    // intersectedHeads //
    //------------------//
    /**
     * Report the heads that intersect the provided stem.
     *
     * @param stem     provided stem
     * @param allHeads all heads in sig
     * @return the intersected heads
     */
    private List<Inter> intersectedHeads (StemInter stem,
                                          List<Inter> allHeads)
    {
        final Line2D median = stem.getMedian();
        final List<Inter> found = new ArrayList<>();

        for (Inter ih : allHeads) {
            if (median.intersects(ih.getBounds())) {
                final double iou = GeoUtil.iou(stem.getBounds(), ih.getBounds());

                if (iou >= constants.minIouStemHead.getSourceValue()) {
                    found.add(ih);
                }
            }
        }

        return found;
    }

    //-----------------------//
    // ledgerHasHeadOrLedger //
    //-----------------------//
    /**
     * Check if the provided ledger has either a note head centered on it
     * (or one step further) or another ledger just further.
     *
     * @param staff    the containing staff
     * @param index    the ledger line index
     * @param ledger   the ledger to check
     * @param allHeads the abscissa-ordered list of heads in the system
     * @return true if OK
     */
    private boolean ledgerHasHeadOrLedger (Staff staff,
                                           int index,
                                           LedgerInter ledger,
                                           List<Inter> allHeads)
    {
        Rectangle ledgerBox = ledger.getBounds();
        ledgerBox.grow(0, scale.getInterline()); // Very high box, but that's OK

        // Check for another ledger on next line
        final int nextIndex = index + Integer.signum(index);
        final List<LedgerInter> nextLedgers = staff.getLedgers(nextIndex);

        if (nextLedgers != null) {
            for (LedgerInter nextLedger : nextLedgers) {
                // Check abscissa compatibility
                if (GeoUtil.xOverlap(ledgerBox, nextLedger.getBounds()) > 0) {
                    return true;
                }
            }
        }

        // Else, check for a note head centered on ledger, or just on next pitch
        final int ledgerPitch = Staff.getLedgerPitchPosition(index);
        final int nextPitch = ledgerPitch + Integer.signum(index);
        final List<Inter> heads = Inters.intersectedInters(
                allHeads,
                GeoOrder.BY_ABSCISSA,
                ledgerBox);

        for (Inter inter : heads) {
            final HeadInter head = (HeadInter) inter;
            final int notePitch = head.getIntegerPitch();

            if ((notePitch == ledgerPitch) || (notePitch == nextPitch)) {
                return true;
            }
        }

        return false;
    }

    //------------//
    // lookupHead //
    //------------//
    /**
     * Lookup a head connected to provided stem, with proper head side and pitch values.
     * Beware side is defined WRT head, not WRT stem.
     * <p>
     * For merged grand staff configuration, search that extend past the middle ledger is handled
     * in the context of the other staff and with a different pitch value.
     *
     * @param stem  the provided stem
     * @param side  desired head side
     * @param pitch desired pitch position
     * @param staff staff the pitch is related to
     * @return the head instance if found, null otherwise
     */
    private Inter lookupHead (StemInter stem,
                              HorizontalSide side,
                              int pitch,
                              Staff staff)
    {
        if (stem.isRemoved()) {
            return null;
        }

        // Very specific handling for merged grand staff
        final Part staffPart = staff.getPart();

        if (staffPart.isMerged()) {
            if ((staff == staffPart.getFirstStaff()) && (pitch == 7)) {
                staff = staffPart.getLastStaff();
                pitch = -5;
            } else if ((staff == staffPart.getLastStaff()) && (pitch == -6)) {
                staff = staffPart.getFirstStaff();
                pitch = 5;
            }
        }

        for (Relation rel : sig.getRelations(stem, HeadStemRelation.class)) {
            HeadStemRelation hsRel = (HeadStemRelation) rel;

            // Check side
            if (hsRel.getHeadSide() == side) {
                // Check pitch in proper staff
                HeadInter head = (HeadInter) sig.getEdgeSource(rel);

                if ((head.getStaff() == staff) && (head.getIntegerPitch() == pitch)) {
                    return head;
                }
            }
        }

        return null;
    }

    //----------------//
    // pruneStemHeads //
    //----------------//
    /**
     * Cut links between the provided stem and its ending head(s) on wrong side.
     *
     * @param stem the stem to process
     * @return true if one or several heads were pruned from the stem
     */
    private boolean pruneStemHeads (StemInter stem)
    {
        if (stem.isVip()) {
            logger.info("VIP pruneStemHeads for {}", stem);
        }

        final Set<Relation> links = sig.getRelations(stem, HeadStemRelation.class);

        int modifs = 0;
        boolean modified;
        StemGeometryScan:
        do {
            modified = false;

            final Line2D stemLine = stem.computeExtendedLine(); // Update geometry

            for (Relation rel : links) {
                // Retrieve the stem portion for this Head -> Stem link
                final HeadInter head = (HeadInter) sig.getEdgeSource(rel);

                // This policy does not apply to percussion heads
                if (head.getShape().isPercussion()) {
                    continue;
                }

                final HeadStemRelation link = (HeadStemRelation) rel;
                final StemPortion portion = link.getStemPortion(head, stemLine, scale);
                final HorizontalSide headSide = link.getHeadSide();

                if (((portion == STEM_BOTTOM) && (headSide != RIGHT)) || ((portion == STEM_TOP)
                        && (headSide != LEFT))) {
                    if (stem.isVip() || head.isVip()) {
                        logger.info("VIP pruned {} from {}", head, stem);
                    }

                    sig.removeEdge(rel);
                    links.remove(rel);
                    modifs++;
                    modified = true;

                    if (link.isInvading()) {
                        if (stem.isVip() || head.isVip()) {
                            logger.info("VIP invasion between {} & {}", head, stem);
                        }

                        sig.insertExclusion(head, stem, Exclusion.ExclusionCause.OVERLAP);
                    }

                    continue StemGeometryScan;
                }
            }
        } while (modified);

        return modifs > 0;
    }

    //--------//
    // reduce //
    //--------//
    /**
     * Reduce all the interpretations and relations of the SIG.
     *
     * @return the collection of removed inters
     */
    private Set<Inter> reduce (ReductionAdapter adapter)
    {
        final Set<Inter> allRemoved = new LinkedHashSet<>();

        logger.debug("S#{} reducing sig ...", system.getId());

        // General exclusions based on overlap
        final List<Inter> headerInters = getHeadersInters();
        final List<Inter> filtered = sig.inters(overlapPredicate).stream() //
                .filter(inter -> !headerInters.contains(inter)) //
                .filter(inter -> !inter.isRemoved()) //
                .filter(inter -> !inter.isImplicit()) //
                .sorted(Inters.byAbscissa) //
                .collect(Collectors.toList());
        detectOverlaps(filtered);
        detectAlterPieces(filtered);
        detectArpeggioPieces();

        // Inters that conflict with frozen inters must be deleted
        adapter.checkFrozens();

        // Make sure all inters have their contextual grade up-to-date
        sig.contextualize();

        adapter.prolog();

        Set<Inter> reduced = new LinkedHashSet<>(); // Reduced inters
        Set<Inter> deleted = new LinkedHashSet<>(); // Deleted inters

        int epoch = 0;

        do {
            logger.debug("S#{} epoch: {}", system.getId(), ++epoch);

            reduced.clear();
            deleted.clear();

            // First, remove all inters with too low contextual grade
            deleted.addAll(contextualizeAndPurge());
            allRemoved.addAll(deleted);

            deleted.addAll(adapter.checkSlurs());
            allRemoved.addAll(deleted);

            int modifs; // modifications done in current iteration

            while ((modifs = adapter.checkConsistencies()) > 0) {
                logger.trace("S#{} modifs: {}", system.getId(), modifs);
            }

            // Remaining exclusions
            reduced.addAll(sig.reduceExclusions());
            allRemoved.addAll(reduced);

            while ((modifs = adapter.checkLateConsistencies()) > 0) {
                logger.trace("S#{} late modifs: {}", system.getId(), modifs);
            }

            logger.trace("S#{} reductions: {}", system.getId(), reduced);
        } while (!reduced.isEmpty() || !deleted.isEmpty());

        return allRemoved;
    }

    //---------------------//
    // reduceAugmentations //
    //---------------------//
    /**
     * Reduce the number of augmentation relations to one, by keeping the best relation.
     *
     * @param rels the augmentation links for the same entity
     * @return the number of relation deleted
     */
    private int reduceAugmentations (Set<Relation> rels)
    {
        int modifs = 0;

        double bestGrade = 0;
        AbstractConnection bestLink = null;

        for (Relation rel : rels) {
            AbstractConnection link = (AbstractConnection) rel;
            double grade = link.getGrade();

            if (grade > bestGrade) {
                bestGrade = grade;
                bestLink = link;
            }
        }

        for (Relation rel : rels) {
            if (rel != bestLink) {
                sig.removeEdge(rel);
                modifs++;
            }
        }

        return modifs;
    }

    //-------------------//
    // reduceFoundations //
    //-------------------//
    /**
     * Reduce all the interpretations and relations of the SIG, on the founding inters
     * (Heads, Stems and Beams).
     * This is meant for the REDUCTION step.
     */
    public void reduceFoundations ()
    {
        reduce(new AdapterForFoundations());
    }

    //---------------------//
    // purgeWeakSmallHeads //
    //---------------------//
    /**
     * On a scan, remove the small black heads still graded below
     * <code>minScanSmallHeadGrade</code> once all is reduced, with the stems they alone hold.
     * <p>
     * Such a head is a piece of something else: the bends of an arpeggio sign (Liszt's second
     * Ballade, Tchaikovsky's Dumka), a clef change, a flat or a rest (Chopin's Winter Wind
     * etude), and it ends as a false grace note. Real ones grade well above. Removed any sooner,
     * these heads let other false symbols survive that they used to beat: the strokes of a sharp
     * read as hollow heads, the loops of a clef change read as hollow heads and a tuplet.
     * <p>
     * On a vector page, small heads are enabled by the font itself, and real ones may grade low.
     */
    private void purgeWeakSmallHeads ()
    {
        if (!VectorSymbols.of(system.getSheet()).isEmpty()) {
            return;
        }

        final double minGrade = constants.minScanSmallHeadGrade.getValue();

        for (Inter inter : sig.inters(HeadInter.class)) {
            if ((inter.getShape() != Shape.NOTEHEAD_BLACK_SMALL) || (inter.getGrade() >= minGrade)) {
                continue;
            }

            final List<Inter> stems = new ArrayList<>();

            for (Relation rel : sig.getRelations(inter, HeadStemRelation.class)) {
                stems.add(sig.getOppositeInter(inter, rel));
            }

            if (inter.isVip()) {
                logger.info("VIP weak small head {} purged", inter);
            }

            inter.remove();

            for (Inter stem : stems) {
                if (!stem.isRemoved() && sig.getRelations(stem, HeadStemRelation.class).isEmpty()) {
                    stem.remove();
                }
            }
        }
    }

    //-------------------------//
    // reduceHeadAugmentations //
    //-------------------------//
    /**
     * Reduce the number of augmentation relations to one, by keeping the augmentation
     * dot located higher in sheet.
     *
     * @param head the related head
     * @param rels the augmentation links for the same head
     * @return the number of relation deleted
     */
    private int reduceHeadAugmentations (HeadInter head,
                                         Set<Relation> rels)
    {
        if (head.isVip()) {
            logger.info(" VIP S#{} reduceHeadAugmentations for {}", system.getId(), head);
        }

        // Sort related dots by ordinate
        final List<Inter> dots = new ArrayList<>();

        for (Relation rel : rels) {
            dots.add(sig.getEdgeSource(rel));
        }

        Collections.sort(dots, Inters.byCenterOrdinate);

        // Select the "best" dot
        AugmentationDotInter selected = null;

        {
            // Try dot above
            final AugmentationDotInter dotAbove = (AugmentationDotInter) dots.get(0);
            final List<AbstractNoteInter> notes = dotAbove.getAugmentedNotes();
            boolean taken = false;

            for (AbstractNoteInter note : notes) {
                if (note instanceof HeadInter && ((note.getIntegerPitch() % 2) != 0)) {
                    taken = true;

                    break;
                }
            }

            if (!taken) {
                selected = dotAbove;
            }
        }

        if (selected == null) {
            // Try dot below
            final AugmentationDotInter dotBelow = (AugmentationDotInter) dots.get(dots.size() - 1);
            final List<AbstractNoteInter> notes = dotBelow.getAugmentedNotes();
            boolean taken = false;

            for (AbstractNoteInter note : notes) {
                if (note instanceof HeadInter && ((note.getIntegerPitch() % 2) != 0)) {
                    taken = true;

                    break;
                }
            }

            if (!taken) {
                selected = dotBelow;
            }
        }

        int modifs = 0;

        for (Relation rel : rels) {
            if (sig.getEdgeSource(rel) != selected) {
                sig.removeEdge(rel);
                modifs++;
            }
        }

        return modifs;
    }

    //-------------//
    // reduceLinks //
    //-------------//
    /**
     * Final global reduction.
     * This is meant for the LINKS step.
     */
    public void reduceLinks ()
    {
        reduce(new AdapterForLinks());
        purgeWeakSmallHeads();
    }

    //
    //    //------------------//
    //    // stemHasHeadAtEnd //
    //    //------------------//
    //    /**
    //     * Check if the stem has at least a head at some end.
    //     *
    //     * @param stem the stem inter
    //     * @return true if OK
    //     */
    //    private boolean stemHasHeadAtEnd (StemInter stem)
    //    {
    //        if (stem.isVip()) {
    //            logger.info("VIP stemHasHeadAtEnd for {}", stem);
    //        }
    //
    //        final Line2D stemLine = stem.computeExtendedLine();
    //
    //        for (Relation rel : sig.getRelations(stem, HeadStemRelation.class)) {
    //            // Check stem portion
    //            HeadStemRelation hsRel = (HeadStemRelation) rel;
    //            Inter head = sig.getOppositeInter(stem, rel);
    //
    //            if (hsRel.getStemPortion(head, stemLine, scale) != STEM_MIDDLE) {
    //                return true;
    //            }
    //        }
    //
    //        return false;
    //    }
    //
    //------------------//
    // smallStemHasTail //
    //------------------//
    /**
     * Check that a stem of small heads only goes on well beyond its last head.
     * <p>
     * The two bends of a quarter rest may be read as two small heads, and its middle stroke as
     * their stem: such a stem ends barely past the heads, while the stem of a grace note goes
     * on for about two interlines, up to its flag or beam (Mozart's Fantasy in D minor, the
     * Pathetique's rondo). The heads then lose their stem, and the rest is read in their place.
     * <p>
     * A vector PDF draws its rests and heads, which are checked against the reading: there, the
     * check is left out: in the vector Moonlight sonata, a stem dropped this way let the lower
     * bend of a clef be read as a slur, and the clef was lost.
     *
     * @param stem the stem inter
     * @return true if OK
     */
    private boolean smallStemHasTail (StemInter stem)
    {
        if (!VectorSymbols.of(system.getSheet()).isEmpty()) {
            return true;
        }

        final Set<HeadInter> heads = stem.getHeads();

        for (HeadInter head : heads) {
            if (!head.getShape().isSmallHead()) {
                return true;
            }
        }

        final int stemDir = stem.computeDirection();

        if (stemDir == 0) {
            return true;
        }

        final Rectangle stemBox = stem.getBounds();
        int tail = Integer.MAX_VALUE;

        for (HeadInter head : heads) {
            final Rectangle headBox = head.getBounds();
            final int dy = (stemDir < 0) ? (headBox.y - stemBox.y)
                    : ((stemBox.y + stemBox.height) - (headBox.y + headBox.height));
            tail = Math.min(tail, dy);
        }

        return tail >= scale.toPixels(constants.minSmallStemTail);
    }

    //----------------------//
    // stemHasSingleHeadEnd //
    //----------------------//
    /**
     * Check if the stem does not have heads at both ends.
     * <p>
     * If heads are found at the "tail side" of the stem, their relations to the stem are removed.
     *
     * @param stem the stem inter
     * @return true if OK
     */
    private boolean stemHasSingleHeadEnd (StemInter stem)
    {
        final Line2D stemLine = stem.computeExtendedLine();
        final int stemDir = stem.computeDirection();

        // With heads on both stem halves, the clearly stronger half wins
        // (e.g. weak fake heads found on the beams at the top of grace notes stems)
        final double midY = (stemLine.getY1() + stemLine.getY2()) / 2;
        final List<Inter> topHeads = new ArrayList<>();
        final List<Inter> bottomHeads = new ArrayList<>();
        double topGrade = 0;
        double bottomGrade = 0;

        for (Relation rel : sig.getRelations(stem, HeadStemRelation.class)) {
            final Inter head = sig.getEdgeSource(rel);

            if (head.getCenter2D().getY() < midY) {
                topHeads.add(head);
                topGrade = Math.max(topGrade, head.getGrade());
            } else {
                bottomHeads.add(head);
                bottomGrade = Math.max(bottomGrade, head.getGrade());
            }
        }

        if ((topGrade > 0) && (bottomGrade > 0)) {
            final List<Inter> weakHeads = (bottomGrade >= (2 * topGrade)) ? topHeads
                    : ((topGrade >= (2 * bottomGrade)) ? bottomHeads : null);

            if (weakHeads != null) {
                // A real head cannot lie close to the stem end opposite to its chord heads
                // (a stem extends well beyond its last head), unlike a head of a wide chord
                final double topY = Math.min(stemLine.getY1(), stemLine.getY2());
                final double bottomY = Math.max(stemLine.getY1(), stemLine.getY2());
                final double maxDy = constants.maxWeakHeadDyFromStemEnd.getValue()
                        * scale.getInterline();
                boolean cut = false;

                for (Inter head : weakHeads) {
                    final double y = head.getCenter2D().getY();
                    final double dy = (weakHeads == topHeads) ? (y - topY) : (bottomY - y);

                    if (dy <= maxDy) {
                        if (stem.isVip() || head.isVip()) {
                            logger.info("VIP cutting weak end relation {} {}", stem, head);
                        }

                        sig.removeEdge(sig.getRelation(head, stem, HeadStemRelation.class));
                        cut = true;
                    }
                }

                if (cut) {
                    return false;
                }
            }
        }

        if (stemDir == 0) {
            return true; // We cannot decide
        }

        final StemPortion forbidden = (stemDir > 0) ? STEM_BOTTOM : STEM_TOP;
        final List<Relation> toRemove = new ArrayList<>();
        final List<Inter> toExclude = new ArrayList<>();

        for (Relation rel : sig.getRelations(stem, HeadStemRelation.class)) {
            HeadStemRelation hsRel = (HeadStemRelation) rel;

            // Check stem portion
            Inter head = sig.getEdgeSource(hsRel);
            StemPortion portion = hsRel.getStemPortion(head, stemLine, scale);

            if (portion == forbidden) {
                if (stem.isVip()) {
                    logger.info("VIP cutting relation between {} and {}", stem, head);
                }

                toRemove.add(hsRel);

                if (hsRel.isInvading()) {
                    if (stem.isVip() || head.isVip()) {
                        logger.info("VIP invasion between {} & {}", head, stem);
                    }

                    toExclude.add(head);
                }
            }
        }

        if (!toRemove.isEmpty()) {
            sig.removeAllEdges(toRemove);

            for (Inter head : toExclude) {
                sig.insertExclusion(head, stem, Exclusion.ExclusionCause.OVERLAP);
            }
        }

        return toRemove.isEmpty();
    }

    //~ Static Methods -----------------------------------------------------------------------------

    //------------//
    // compatible //
    //------------//
    /**
     * Check whether the two provided Inter instance can overlap.
     *
     * @param left  an inter
     * @param right another inter
     * @return true if overlap is accepted, false otherwise
     */
    private static boolean compatible (Inter left,
                                       Inter right)
    {
        final Class<?> oneClass = left.getClass();

        if (right instanceof AbstractBeamInter) {
            for (Class<?> classe : beamCompClasses) {
                if (classe.isAssignableFrom(oneClass)) {
                    return true;
                }
            }
        } else if (right instanceof SlurInter) {
            for (Class<?> classe : slurCompClasses) {
                if (classe.isAssignableFrom(oneClass)) {
                    return true;
                }
            }
        } else if (right instanceof StemInter) {
            for (Class<?> classe : stemCompClasses) {
                if (classe.isAssignableFrom(oneClass)) {
                    return true;
                }
            }
        }

        return false;
    }

    //-------------------//
    // wordMatchesSymbol //
    //-------------------//
    /**
     * Check whether the word and the symbol might represent the same thing, after all.
     *
     * @param wordInter text word
     * @param symbol    symbol
     */
    private static boolean wordMatchesSymbol (WordInter wordInter,
                                              StringSymbolInter symbol)
    {
        logger.debug("Comparing {} and {}", wordInter, symbol);

        final String symbolString = symbol.getSymbolString();

        if (wordInter.getValue().equalsIgnoreCase(symbolString)) {
            logger.trace("Match found");

            //TODO: Perhaps more checks on word/sentence?
            return true;
        }

        return false;
    }

    //-----------------------//
    // AdapterForFoundations //
    //-----------------------//
    private class AdapterForFoundations
            extends ReductionAdapter
    {
        @Override
        public int checkConsistencies ()
        {
            logger.debug("S#{} checkConsistencies", system.getId());

            int modifs = 0;

            modifs += splitStemsOfTwoVoices();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkStemEndingHeads();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkHeads();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkHooksHaveStem();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkBeamsHaveBothStems();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkLedgers();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkStems();
            deleted.addAll(contextualizeAndPurge());

            return modifs;
        }

        @Override
        public int checkLateConsistencies ()
        {
            logger.debug("S#{} checkLateConsistencies", system.getId());

            int modifs = 0;

            analyzeChords(); // Heads size compatibility & beams size compatibility
            reduced.addAll(sig.reduceExclusions());
            deleted.addAll(contextualizeAndPurge());

            //
            //            modifs += checkStemsLengths();
            //            deleted.addAll(contextualizeAndPurge());
            //
            return modifs;
        }

        @Override
        public void prolog ()
        {
            logger.debug("S#{} prolog", system.getId());

            ///analyzeHeadStems(); // Check there is at most one stem on each side of any head
            analyzeChords(); // Heads & beams compatibility
        }
    }

    //-----------------//
    // AdapterForLinks //
    //-----------------//
    private class AdapterForLinks
            extends ReductionAdapter
    {
        @Override
        public int checkConsistencies ()
        {
            int modifs = 0;

            modifs += checkAbnormals();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkRomans();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkStemEndingHeads();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkHeads();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkDoubleAlters();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkTimeNumbers();
            checkTimeSignatures();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkArticulations();
            modifs += checkAugmentationDots();
            modifs += checkAugmentedHeads();
            modifs += checkAugmentedRests();
            modifs += checkAugmentedDots();
            deleted.addAll(contextualizeAndPurge());

            modifs += checkIsolatedAlters();
            modifs += checkMeasureCounts();
            deleted.addAll(contextualizeAndPurge());

            return modifs;
        }

        @Override
        public void checkFrozens ()
        {
            analyzeFrozenInters();
        }

        @Override
        public Set<Inter> checkSlurs ()
        {
            return checkSlurOnTuplet();
        }

        @Override
        public void prolog ()
        {
            // Still needed because of cue beams
            analyzeChords();
        }
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Scale.Fraction minMixedHeadsDx = new Scale.Fraction(
                0.75,
                "Minimum horizontal distance between a black head and a void head on one stem");

        private final Scale.Fraction minMixedHeadsDy = new Scale.Fraction(
                0.4,
                "Minimum vertical distance between a black head and a void head on one stem");

        private final Scale.Fraction relinkMarginX = new Scale.Fraction(
                0.25,
                "Maximum abscissa gap between a drawn head with no stem and the stem of its chord");

        private final Scale.Fraction minRelinkDy = new Scale.Fraction(
                0.75,
                "Minimum ordinate distance between two heads on the same side of a stem");

        private final Scale.Fraction minVoiceTail = new Scale.Fraction(
                1.5,
                "Minimum tail of a stem beyond its heads, on both sides, to be perhaps two stems");

        private final Constant.Ratio maxAlterPieceHeadGrade = new Constant.Ratio(
                0.4,
                "Maximum own grade of a hollow head read on the strokes of an accidental");

        private final Constant.Ratio minAlterPieceGrade = new Constant.Ratio(
                0.35,
                "Minimum grade of an accidental to take the inters on its strokes as pieces of it");
        private final Constant.Ratio minScanSmallHeadGrade = new Constant.Ratio(
                0.5,
                "Minimum grade of a small black head kept on a scan after reduction");

        private final Scale.Fraction maxTwinShift = new Scale.Fraction(
                0.15,
                "Maximum shift between the centers of two heads read at the same place");

        private final Scale.Fraction minSmallStemTail = new Scale.Fraction(
                1.0,
                "Minimum stem length beyond the last of its small heads");

        private final Constant.Ratio maxWeakHeadDyFromStemEnd = new Constant.Ratio(
                1.5,
                "Maximum distance (in interlines) from stem end for a weak head to be cut");

        private final Scale.Fraction minCrossingStemExtension = new Scale.Fraction(
                0.2,
                "Minimum stem extension beyond each border of a beam it crosses");

        private final Scale.Fraction maxTupletSlurWidth = new Scale.Fraction(
                3,
                "Maximum width for slur around tuplet");

        private final Constant.Ratio minArpeggioPieceGrade = new Constant.Ratio(
                0.6,
                "Minimum grade of an arpeggio to take the poor heads on its wiggle as pieces of it");

        private final Constant.Ratio maxArpeggioPieceHeadGrade = new Constant.Ratio(
                0.4,
                "Maximum own grade of a hollow head read on the wiggle of an arpeggio");

        private final Constant.Integer arpeggioPieceMargin = new Constant.Integer(
                "pixels",
                2,
                "Margin around an arpeggio to hold the pieces of it");

        private final Constant.Ratio minIou = new Constant.Ratio(
                0.05,
                "Minimum IOU to detect general overlap");

        private final Constant.Ratio minIouStemHead = new Constant.Ratio(
                0.02,
                "Minimum IOU between stem and intersected heads");

        private final Constant.Ratio ledgerVerticalMarginRatio = new Constant.Ratio(
                0.33,
                "Ratio of staff interline to fix shared ledgers");

        private final Constant.Ratio maxThinBeamRatio = new Constant.Ratio(
                0.75,
                "Maximum thickness ratio of a standard beam that may bear small heads");

        private final Constant.Ratio maxGhostHeadGrade = new Constant.Ratio(
                0.3,
                "Maximum grade of a standard head ignored on a stem bearing a better small head");
        private final Constant.Ratio minClefPieceOverlap = new Constant.Ratio(
                0.667,
                "Minimum part of a clef piece lying within the clef");

        private final Constant.Ratio minPoorHeadClefOverlap = new Constant.Ratio(
                0.5,
                "Minimum part of a poor hollow head lying within the clef to be a clef piece");

        private final Constant.Ratio maxPoorHollowHeadGrade = new Constant.Ratio(
                0.4,
                "Maximum own grade of a poor hollow head");
        private final Constant.Ratio maxBarlineStemHeadGrade = new Constant.Ratio(
                0.3,
                "Maximum own grade of all heads of a stem that gives way to a barline");

        private final Constant.Ratio minBarlineGradeOverStem = new Constant.Ratio(
                0.7,
                "Minimum own grade of a barline that a stem of poor heads gives way to");

        private final Constant.Ratio maxBarlineStemSmallHeadGrade = new Constant.Ratio(
                0.5,
                "Maximum own grade of all small heads of a stem that gives way to a barline, on a scan");
    }

    //------------------//
    // ReductionAdapter //
    //------------------//
    private abstract static class ReductionAdapter
    {
        Set<Inter> deleted = new LinkedHashSet<>();

        Set<Inter> reduced = new LinkedHashSet<>();

        public int checkConsistencies ()
        {
            return 0; // Void by default
        }

        public void checkFrozens ()
        {
            // Void by default
        }

        public int checkLateConsistencies ()
        {
            return 0; // Void by default
        }

        public Set<Inter> checkSlurs ()
        {
            return Collections.emptySet();
        }

        public void prolog ()
        {
            // Void by default
        }
    }

    //~ Enumerations -------------------------------------------------------------------------------

    /** Standard vs Small size. */
    private static enum Size
    {
        STANDARD,
        SMALL;
    }
}
