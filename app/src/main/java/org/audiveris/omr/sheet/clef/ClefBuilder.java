//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                      C l e f B u i l d e r                                     //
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
package org.audiveris.omr.sheet.clef;

import org.audiveris.omr.classifier.Classifier;
import org.audiveris.omr.classifier.Evaluation;
import org.audiveris.omr.classifier.ShapeClassifier;
import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.glyph.Glyph;
import org.audiveris.omr.glyph.GlyphCluster;
import org.audiveris.omr.glyph.GlyphFactory;
import org.audiveris.omr.glyph.GlyphLink;
import org.audiveris.omr.glyph.Glyphs;
import org.audiveris.omr.glyph.Grades;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.image.PixelSource;
import static org.audiveris.omr.glyph.Shape.C_CLEF;
import static org.audiveris.omr.glyph.Shape.F_CLEF;
import static org.audiveris.omr.glyph.Shape.G_CLEF;
import static org.audiveris.omr.glyph.Shape.G_CLEF_8VA;
import static org.audiveris.omr.glyph.Shape.G_CLEF_8VB;
import static org.audiveris.omr.glyph.Shape.PERCUSSION_CLEF;
import static org.audiveris.omr.run.Orientation.VERTICAL;
import org.audiveris.omr.run.RunTable;
import org.audiveris.omr.run.RunTableFactory;
import org.audiveris.omr.sheet.Picture;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.Scale.InterlineScale;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.grid.LineInfo;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sheet.header.StaffHeader;
import org.audiveris.omr.sig.GradeUtil;
import org.audiveris.omr.sig.SIGraph;
import org.audiveris.omr.sig.inter.ClefInter;
import org.audiveris.omr.sig.inter.ClefInter.ClefKind;
import org.audiveris.omr.sig.inter.Inter;
import org.audiveris.omr.sig.inter.Inters;
import org.audiveris.omr.sig.relation.ClefKeyRelation;
import org.audiveris.omr.sig.relation.Exclusion;
import org.audiveris.omr.ui.symbol.FontSymbol;
import org.audiveris.omr.ui.symbol.MusicFamily;
import org.audiveris.omr.ui.symbol.MusicFont;
import static org.audiveris.omr.util.HorizontalSide.LEFT;
import static org.audiveris.omr.util.HorizontalSide.RIGHT;
import org.audiveris.omr.util.Navigable;
import org.audiveris.omr.util.VerticalSide;

import org.jgrapht.alg.connectivity.ConnectivityInspector;
import org.jgrapht.graph.SimpleGraph;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ij.process.Blitter;
import ij.process.ByteProcessor;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Class <code>ClefBuilder</code> extracts the clef symbol at the beginning of a staff.
 * <p>
 * Retrieving the clef kind (Treble, Bass, Alto or Tenor) is important for checking consistency with
 * potential key signature in the staff.
 *
 * @author Hervé Bitteur
 */
public class ClefBuilder
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(ClefBuilder.class);

    /**
     * All possible clef symbols at beginning of staff: all but small clefs.
     * Octave bass clefs are reported to be extremely
     * <a href="http://en.wikipedia.org/wiki/Clef#Octave_clefs">rare</a>.
     */
    private static final EnumSet<Shape> HEADER_CLEF_SHAPES = EnumSet.of(
            F_CLEF,
            G_CLEF,
            G_CLEF_8VA,
            G_CLEF_8VB,
            C_CLEF,
            PERCUSSION_CLEF);

    /** Pitch of the bass clef dot above the F line. */
    private static final int UPPER_DOT_PITCH = -3;

    /** Pitch of the bass clef dot below the F line. */
    private static final int LOWER_DOT_PITCH = -1;

    /**
     * All possible clef symbols on a 1-line staff.
     */
    private static final EnumSet<Shape> ONE_LINE_CLEF_SHAPES = EnumSet.of(PERCUSSION_CLEF);

    //~ Instance fields ----------------------------------------------------------------------------

    /** Dedicated staff to analyze. */
    private final Staff staff;

    /** Clef range info. */
    private final StaffHeader.Range range;

    /** The containing system. */
    @Navigable(false)
    private final SystemInfo system;

    /** The related SIG. */
    private final SIGraph sig;

    /** The related sheet. */
    @Navigable(false)
    private final Sheet sheet;

    /** Related scale. */
    private final Scale scale;

    /** Scale-dependent parameters. */
    private final Parameters params;

    /** Outer clef area. */
    private Rectangle outerRect;

    /** Inner clef area. */
    private Rectangle innerRect;

    /** Shape classifier to use. */
    private final Classifier classifier = ShapeClassifier.getInstance();

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new ClefBuilder object.
     *
     * @param staff the underlying staff
     */
    public ClefBuilder (Staff staff)
    {
        this.staff = staff;

        system = staff.getSystem();
        sig = system.getSig();
        sheet = system.getSheet();
        scale = sheet.getScale();
        params = new Parameters(scale, staff.getSpecificInterline());

        final StaffHeader header = staff.getHeader();

        if (header.clefRange != null) {
            range = header.clefRange;
        } else {
            header.clefRange = (range = new StaffHeader.Range());
        }
    }

    //~ Methods ------------------------------------------------------------------------------------

    //-----------//
    // findClefs //
    //-----------//
    /**
     * Retrieve the most probable clef(s) at beginning of staff.
     * <p>
     * At this time, we can keep several clef kinds. Final choice may be postponed until key
     * retrieval, unless maximum potential key impact could not modify the selection of best clef.
     */
    public void findClefs ()
    {
        // Define outer & inner lookup areas
        outerRect = getOuterRect();
        innerRect = getInnerRect(outerRect);

        // The user may have inserted an artificial clef
        for (Inter inter : system.getSig().inters(ClefInter.class)) {
            if (outerRect.contains(inter.getCenter())) {
                registerClefs(Arrays.asList((ClefInter) inter));
                logger.info("Using {}", inter);

                return;
            }
        }

        // First attempt, using both outer & inner areas
        Map<ClefKind, ClefInter> bestMap = getBestMap(true);

        if (bestMap.isEmpty()) {
            // Second attempt, focused on inner area only
            bestMap = getBestMap(false);
        }

        // Register the remaining candidates, unless none of them is really a clef: the
        // header is erased before symbols are read, so a clef found on the first note
        // column of a staff that prints none takes that music with it.
        // The floor is low, for the faint clefs of old prints, but a weak C clef is most
        // often a misread treble or bass clef.
        if (!bestMap.isEmpty() && (bestGrade(bestMap) >= constants.minRegisteredGrade
                .getValue()) && !isWeakCClef(bestMap)) {
            registerClefs(bestMap.values());
        } else if (!staff.isOneLineStaff()) {
            logger.debug("Staff#{} no header clef registered, candidates: {}", staff.getId(),
                    bestMap.values());

            // Last resort: a bass clef the classifier does not know (the old English form,
            // shaped like a reversed C, for instance) still has its two dots around the F line.
            final ClefInter bass = findDottedBassClef();

            if (bass != null) {
                final ClefInter weak = bestMap.get(ClefKind.BASS);

                if (weak != null) {
                    // The dots confirm the classifier's own weak bass clef: keep its glyph
                    registerClefs(Arrays.asList(weak));
                } else {
                    registerClefs(Arrays.asList(bass));
                    final Rectangle box = bass.getGlyph().getBounds();
                    staff.setClefStop(box.x + box.width - 1);
                }

                logger.debug("Staff#{} bass clef found by its dots: {}", staff.getId(), bass);
            }
        }
    }

    //--------------------//
    // findDottedBassClef //
    //--------------------//
    /**
     * Retrieve a bass clef by its two dots, one in either space around the F line (the
     * second line from the top), right after a large glyph that crosses that line.
     * <p>
     * Every bass clef has the dots, whatever the shape of its body, and no other header
     * symbol puts two of them there: repeat dots surround the middle line.
     * The dots are looked for column by column in the staff-free image, since in a scan
     * one of them often touches the clef body through what is left of a staff line.
     *
     * @return the bass clef, not yet registered, or null
     */
    private ClefInter findDottedBassClef ()
    {
        final ByteProcessor source = sheet.getPicture().getSource(Picture.SourceKey.NO_STAFF);
        final List<LineInfo> lines = staff.getLines();
        final int xMin = outerRect.x;
        // The dots of a wide clef can lie a bit beyond the usual clef area
        final int xMax = Math.min(
                source.getWidth() - 2,
                outerRect.x + outerRect.width - 1 + params.maxDotSize);
        final List<int[]> uppers = new ArrayList<>();
        final List<int[]> lowers = new ArrayList<>();
        List<Glyph> parts = null;
        int start = -1;

        for (int x = xMin; x <= xMax + 1; x++) {
            final int[] upper = (x <= xMax) ? spaceDot(source, x, lines.get(0), lines.get(1))
                    : null;
            final int[] lower = (upper != null) ? spaceDot(source, x, lines.get(1), lines.get(2))
                    : null;

            if (lower != null) {
                if (start < 0) {
                    start = x;
                    uppers.clear();
                    lowers.clear();
                }

                uppers.add(upper);
                lowers.add(lower);
            } else if (start >= 0) {
                final int stop = x - 1;

                if (isDot(source, start, stop, uppers, xMax) && isDot(
                        source,
                        start,
                        stop,
                        lowers,
                        xMax)) {
                    if (parts == null) {
                        parts = getAllParts();
                    }

                    final List<Glyph> clefParts = getDottedClefParts(parts, start, stop);

                    if (!clefParts.isEmpty()) {
                        final Glyph glyph = system.registerGlyph(
                                GlyphFactory.buildGlyph(clefParts),
                                null);

                        return ClefInter.create(
                                glyph,
                                F_CLEF,
                                constants.dottedClefGrade.getValue(),
                                staff,
                                ClefKind.BASS);
                    }
                }

                start = -1;
            }
        }

        return null;
    }

    //-------//
    // isDot //
    //-------//
    /**
     * Tell whether the dot runs found in columns [start, stop] of a space make a dot: a
     * blob wide enough that keeps its height across its width, with white on its right.
     * <p>
     * A slanted stroke, such as part of a treble clef, also gives short runs in a space, but
     * they move up or down from column to column.
     *
     * @param source staff-free image
     * @param start  first column with a dot run
     * @param stop   last column with a dot run
     * @param runs   the dot run (first, last ordinates) of each column
     * @param xMax   maximum abscissa to look at
     * @return true if so
     */
    private boolean isDot (ByteProcessor source,
                           int start,
                           int stop,
                           List<int[]> runs,
                           int xMax)
    {
        int top = Integer.MAX_VALUE;
        int bottom = Integer.MIN_VALUE;
        double minMid = Double.MAX_VALUE;
        double maxMid = -Double.MAX_VALUE;

        for (int[] run : runs) {
            top = Math.min(top, run[0]);
            bottom = Math.max(bottom, run[1]);
            minMid = Math.min(minMid, 0.5 * (run[0] + run[1]));
            maxMid = Math.max(maxMid, 0.5 * (run[0] + run[1]));
        }

        if (((stop - start + 1) < params.minDotSize) || ((maxMid - minMid) > params.maxDotDrift)) {
            return false;
        }

        // White must follow the dot (on its left it may touch the clef body); its thinner
        // right edge columns have no dot run of their own
        int right = stop;

        while ((right < xMax) && hasInk(source, right + 1, top, bottom)) {
            right++;
        }

        return (right < xMax) && ((right - start + 1) <= params.maxDotSize);
    }

    //--------//
    // hasInk //
    //--------//
    private static boolean hasInk (ByteProcessor source,
                                   int x,
                                   int yMin,
                                   int yMax)
    {
        for (int y = yMin; y <= yMax; y++) {
            if (source.get(x, y) == PixelSource.FOREGROUND) {
                return true;
            }
        }

        return false;
    }

    //----------//
    // spaceDot //
    //----------//
    /**
     * Report the ink run of a dot in the space between two staff lines at abscissa x.
     *
     * @param source staff-free image
     * @param x      abscissa
     * @param above  the line above the space
     * @param below  the line below the space
     * @return the run ordinates (first, last), or null if there is no such dot
     */
    private int[] spaceDot (ByteProcessor source,
                            int x,
                            LineInfo above,
                            LineInfo below)
    {
        final double thickness = Math.max(above.getThickness(), below.getThickness());

        return dotRun(
                source,
                x,
                above.yAt(x),
                below.yAt(x),
                (int) Math.ceil(thickness / 2) + 1,
                params.minDotSize,
                params.maxDotSize,
                params.maxDotShift);
    }

    //--------//
    // dotRun //
    //--------//
    /**
     * Report the ink run of a dot in a staff space at abscissa x: the only run in the space
     * (lines and their margin excluded), short, near the middle of the space, and leaving
     * some white.
     *
     * @param source   staff-free image
     * @param x        abscissa
     * @param yAbove   ordinate of the line above the space
     * @param yBelow   ordinate of the line below the space
     * @param margin   distance kept from each line
     * @param minSize  minimum run length
     * @param maxSize  maximum run length
     * @param maxShift maximum distance of the run middle from the space middle
     * @return the run ordinates (first, last), or null if there is no such dot
     */
    static int[] dotRun (ByteProcessor source,
                         int x,
                         int yAbove,
                         int yBelow,
                         int margin,
                         int minSize,
                         int maxSize,
                         double maxShift)
    {
        final int yMin = Math.max(0, yAbove + margin);
        final int yMax = Math.min(source.getHeight() - 1, yBelow - margin);

        if ((yMax <= yMin) || (x < 0) || (x >= source.getWidth())) {
            return null;
        }

        int[] run = null;
        int first = -1;

        for (int y = yMin; y <= (yMax + 1); y++) {
            final boolean ink = (y <= yMax) && (source.get(x, y) == PixelSource.FOREGROUND);

            if (ink) {
                if (first < 0) {
                    first = y;
                }
            } else if (first >= 0) {
                if (run != null) {
                    return null; // More than one run
                }

                run = new int[] { first, y - 1 };
                first = -1;
            }
        }

        if (run == null) {
            return null;
        }

        final int length = run[1] - run[0] + 1;
        final double middle = 0.5 * (yAbove + yBelow);

        if ((length < minSize) || (length > maxSize) || (length > (yMax - yMin))
                || (Math.abs((0.5 * (run[0] + run[1])) - middle) > maxShift)) {
            return null;
        }

        return run;
    }

    //-------------//
    // getAllParts //
    //-------------//
    /**
     * Retrieve all glyph instances of the outer area that reach the inner area, however many.
     *
     * @return the parts
     */
    private List<Glyph> getAllParts ()
    {
        final ByteProcessor source = sheet.getPicture().getSource(Picture.SourceKey.NO_STAFF);
        final ByteProcessor buf = new ByteProcessor(outerRect.width, outerRect.height);
        buf.copyBits(source, -outerRect.x, -outerRect.y, Blitter.COPY);

        final RunTable runTable = new RunTableFactory(VERTICAL).createTable(buf);
        final List<Glyph> parts = GlyphFactory.buildGlyphs(runTable, outerRect.getLocation());
        parts.removeIf(
                part -> (part.getWeight() < params.minPartWeight) || !part.getBounds().intersects(
                        innerRect));

        return parts;
    }

    //--------------------//
    // getDottedClefParts //
    //--------------------//
    /**
     * Retrieve the parts of a bass clef whose dots occupy the abscissae [dotsLeft, dotsRight].
     * <p>
     * Its body is the heaviest part that starts left of the dots and reaches them. Like any
     * bass clef body it must be tall and wide enough, cross the F line, and end above the
     * bottom of the staff: an alto clef spans the whole staff, a treble clef goes past it on
     * both sides. Parts within the body box (the inner curl of an old clef) and the dots
     * complete the clef.
     *
     * @param parts     all parts
     * @param dotsLeft  first abscissa of the dots
     * @param dotsRight last abscissa of the dots
     * @return the clef parts, empty if there is no such body
     */
    private List<Glyph> getDottedClefParts (List<Glyph> parts,
                                            int dotsLeft,
                                            int dotsRight)
    {
        Glyph body = null;

        for (Glyph part : parts) {
            final Rectangle b = part.getBounds();
            final int right = b.x + b.width - 1;

            if ((b.x < dotsLeft) && (right >= dotsLeft - params.maxBodyGap) && ((body == null)
                    || (part.getWeight() > body.getWeight()))) {
                body = part;
            }
        }

        if (body == null) {
            return Collections.emptyList();
        }

        // Staff-line removal can cut a thin body where the lines ran: gather the pieces
        // left of the dots, within the reach of a body (three interlines).
        final int reach = dotsLeft - (3 * scale.getInterline());
        Rectangle box = body.getBounds();
        int bodyWeight = body.getWeight();

        for (Glyph part : parts) {
            final Rectangle b = part.getBounds();

            if ((part != body) && (b.x >= reach) && ((b.x + b.width - 1) < dotsLeft)) {
                box = box.union(b);
                bodyWeight += part.getWeight();
            }
        }

        final double x = box.getCenterX();
        final double top = staff.pitchPositionOf(new Point2D.Double(x, box.y));
        final double bottom = staff.pitchPositionOf(new Point2D.Double(x, box.y + box.height));

        if ((box.height < params.minBodyHeight) || (box.width < params.minBodyWidth)
                || (bodyWeight < (constants.minBodyWeightRatio.getValue()
                        * params.minGlyphWeight)) || (top > UPPER_DOT_PITCH)
                || (top < constants.minBodyTopPitch.getValue()) || (bottom < LOWER_DOT_PITCH)
                || (bottom > constants.maxBodyBottomPitch.getValue())) {
            return Collections.emptyList();
        }

        final List<Glyph> clefParts = new ArrayList<>();

        for (Glyph part : parts) {
            final Rectangle b = part.getBounds();

            if (box.contains(b) || ((b.x <= dotsRight) && (b.x + b.width - 1 >= dotsLeft)
                    && (b.y < box.y + box.height) && (b.y + b.height > box.y))) {
                clefParts.add(part); // Body, inner parts, dots
            }
        }

        return clefParts;
    }

    //--------------//
    // findWeakClef //
    //--------------//
    /**
     * Retrieve a header clef too weak to be registered on its own, when its kind is one
     * this staff shows clearly on other systems of the sheet.
     * <p>
     * A real clef can grade low: a treble clef with its octave mark next to a part name, for
     * instance. A staff that prints no clef shows none clearly anywhere, so it gets none here.
     * Only the best candidate is considered, so that a clef change is not forced back to the
     * clef of the other systems.
     *
     * @param kinds the clef kinds clearly read for this staff on other systems
     * @return the clef registered, or null
     */
    public ClefInter findWeakClef (Set<ClefKind> kinds)
    {
        outerRect = getOuterRect();
        innerRect = getInnerRect(outerRect);

        Map<ClefKind, ClefInter> bestMap = getBestMap(true);

        if (bestMap.isEmpty()) {
            bestMap = getBestMap(false);
        }

        ClefInter best = null;

        for (ClefInter clef : bestMap.values()) {
            if ((best == null) || (clef.getGrade() > best.getGrade())) {
                best = clef;
            }
        }

        if ((best == null) || !kinds.contains(best.getKind())) {
            return null;
        }

        registerClefs(Arrays.asList(best));
        selectClef();

        return staff.getHeader().clef;
    }

    //-----------//
    // bestGrade //
    //-----------//
    /**
     * Report the best grade among the clef candidates.
     *
     * @param bestMap the candidate clefs, per kind
     * @return the highest grade, 0 if there is none
     */
    private static double bestGrade (Map<ClefKind, ClefInter> bestMap)
    {
        double best = 0;

        for (ClefInter clef : bestMap.values()) {
            best = Math.max(best, clef.getGrade());
        }

        return best;
    }

    //-------------//
    // isWeakCClef //
    //-------------//
    /**
     * Tell whether the best clef candidate is a C clef too weak to be trusted.
     * <p>
     * The registration floor is low so that the faint treble and bass clefs of old prints
     * are kept. A weak C clef is most often a misread one of those.
     *
     * @param bestMap the candidate clefs, per kind
     * @return true if the best candidate is a C clef below the minimum C clef grade
     */
    private static boolean isWeakCClef (Map<ClefKind, ClefInter> bestMap)
    {
        ClefInter best = null;

        for (ClefInter clef : bestMap.values()) {
            if ((best == null) || (clef.getGrade() > best.getGrade())) {
                best = clef;
            }
        }

        return (best != null) && (best.getShape() == C_CLEF) && (best.getGrade() < constants
                .minCClefGrade.getValue());
    }

    //-------------//
    // plainOctave //
    //-------------//
    /**
     * Take an octave-up clef read on weak evidence as the plain clef.
     * <p>
     * The octave mark is a small detail, not to be claimed when the clef itself is in doubt.
     * Octave-up clefs are rare, while the octave-down treble clef is the usual tenor clef: only
     * the octave-up forms are concerned.
     *
     * @param shape the shape assigned by the classifier
     * @param grade the clef grade
     * @return the shape to use
     */
    private static Shape plainOctave (Shape shape,
                                      double grade)
    {
        if (grade >= constants.minOctaveGrade.getValue()) {
            return shape;
        }

        return switch (shape) {
        case G_CLEF_8VA -> G_CLEF;
        case F_CLEF_8VA -> F_CLEF;
        default -> shape;
        };
    }

    //------------//
    // getBestMap //
    //------------//
    /**
     * Retrieve the map of best clefs, organized per kind.
     *
     * @param isFirstPass true for first pass only
     * @return the bestMap found
     */
    private Map<ClefKind, ClefInter> getBestMap (boolean isFirstPass)
    {
        List<Glyph> parts = getParts(isFirstPass);

        // Formalize parts relationships in a global graph
        SimpleGraph<Glyph, GlyphLink> graph = Glyphs.buildLinks(parts, params.maxPartGap);
        List<Set<Glyph>> sets = new ConnectivityInspector<>(graph).connectedSets();
        logger.debug("Staff#{} sets: {}", staff.getId(), sets.size());

        // Best inter per clef kind
        Map<ClefKind, ClefInter> bestMap = new EnumMap<>(ClefKind.class);

        for (Set<Glyph> set : sets) {
            // Use only the subgraph for this set
            SimpleGraph<Glyph, GlyphLink> subGraph = GlyphCluster.getSubGraph(set, graph, false);
            ClefAdapter adapter = new ClefAdapter(subGraph, bestMap);
            new GlyphCluster(adapter, null).decompose();

            int trials = adapter.trials;
            logger.debug("Staff#{} clef parts:{} trials:{}", staff.getId(), set.size(), trials);
        }

        // Discard poor candidates as much as possible
        if (bestMap.size() > 1) {
            purgeClefs(bestMap);
        }

        return bestMap;
    }

    //--------------//
    // getInnerRect //
    //--------------//
    /**
     * Report the inner rectangle within the outer rectangle.
     *
     * @param outer provided outer rectangle
     * @return the inner rectangle
     */
    private Rectangle getInnerRect (Rectangle outer)
    {
        // Core rectangle
        Rectangle inner = new Rectangle(outer);
        inner.grow(0, -params.yCoreMargin);
        inner.x += params.xCoreMargin;
        inner.width -= params.xCoreMargin;
        staff.addAttachment("c", inner);

        return inner;
    }

    //--------------//
    // getOuterRect //
    //--------------//
    /**
     * Report the outer rectangle.
     * <p>
     * To cope with overlapping clefs across staves, the roi cannot vertically extend past the
     * middle of gutter with a neighboring staff.
     *
     * @return the outer rectangle
     */
    private Rectangle getOuterRect ()
    {
        final int xMin = range.browseStart;
        final int xMax = range.browseStop;
        final int xMid = (xMin + xMax) / 2;

        // Determine upper limit
        final int staffTop = staff.getFirstLine().yAt(xMid);
        int yMin = Math.max(0, staffTop - params.aboveStaff);

        // Staff above?
        for (Staff st : sheet.getStaffManager().vertNeighbors(staff, VerticalSide.TOP)) {
            if ((st.getAbscissa(LEFT) < xMid) && (st.getAbscissa(RIGHT) > xMid)) {
                final int yLast = st.getLastLine().yAt(xMid);
                yMin = Math.max(yMin, (int) Math.ceil(0.5 * (yLast + staffTop + 1)));
            }
        }

        // Determine lower limit
        final int staffBottom = staff.getLastLine().yAt(xMid);
        int yMax = Math.min(sheet.getHeight() - 1, staffBottom + params.belowStaff);

        // Staff below?
        for (Staff st : sheet.getStaffManager().vertNeighbors(staff, VerticalSide.BOTTOM)) {
            if ((st.getAbscissa(LEFT) < xMid) && (st.getAbscissa(RIGHT) > xMid)) {
                final int yFirst = st.getFirstLine().yAt(xMid);
                yMax = Math.min(yMax, (int) Math.floor(0.5 * ((staffBottom + yFirst) - 1)));
            }
        }

        Rectangle outer = new Rectangle(xMin, yMin, xMax - xMin + 1, yMax - yMin + 1);
        outer.grow(-params.beltMargin, 0);
        staff.addAttachment("C", outer);

        return outer;
    }

    //----------//
    // getParts //
    //----------//
    /**
     * Retrieve all glyph instances that could be part of clef.
     *
     * @param isFirstPass true for first pass
     * @return clef possible parts
     */
    private List<Glyph> getParts (boolean isFirstPass)
    {
        final Rectangle rect = isFirstPass ? outerRect : innerRect;

        // Grab pixels out of staff-free source
        ByteProcessor source = sheet.getPicture().getSource(Picture.SourceKey.NO_STAFF);
        ByteProcessor buf = new ByteProcessor(rect.width, rect.height);
        buf.copyBits(source, -rect.x, -rect.y, Blitter.COPY);

        // Extract parts
        RunTable runTable = new RunTableFactory(VERTICAL).createTable(buf);
        List<Glyph> parts = GlyphFactory.buildGlyphs(runTable, rect.getLocation());

        // Keep only interesting parts
        purgeParts(parts, isFirstPass);

        system.registerGlyphs(parts, null);
        logger.debug("{} parts: {}", this, parts.size());

        return parts;
    }

    //------------//
    // purgeClefs //
    //------------//
    private void purgeClefs (Map<ClefKind, ClefInter> bestMap)
    {
        final double maxContrib = ClefKeyRelation.maxContributionForClef();
        final List<ClefInter> inters = new ArrayList<>(bestMap.values());
        Collections.sort(inters, Inters.byReverseGrade);

        interLoop:
        for (int i = 0; i < inters.size(); i++) {
            final double grade = inters.get(i).getGrade();

            for (int j = i + 1; j < inters.size(); j++) {
                final ClefInter other = inters.get(j);
                final double maxOtherCtx = GradeUtil.contextual(other.getGrade(), maxContrib);

                if (grade > maxOtherCtx) {
                    // Cut here since, whatever the key, no other clef can beat the best clef
                    for (ClefInter poor : inters.subList(j, inters.size())) {
                        logger.debug("Staff#{} discarding poor {}", staff.getId(), poor);
                        bestMap.remove(poor.getKind());
                    }

                    return;
                }
            }
        }
    }

    //------------//
    // purgeParts //
    //------------//
    /**
     * Purge the population of parts candidates as much as possible, since the cost
     * of their later combinations is exponential.
     *
     * @param parts       the collection to purge
     * @param isFirstPass true for first pass
     */
    private void purgeParts (List<Glyph> parts,
                             boolean isFirstPass)
    {
        for (Iterator<Glyph> it = parts.iterator(); it.hasNext();) {
            final Glyph part = it.next();

            if ((part.getWeight() < params.minPartWeight) //
                    || (isFirstPass && !part.getBounds().intersects(innerRect))) {
                it.remove();
            }
        }

        if (parts.size() > params.maxPartCount) {
            Collections.sort(parts, Glyphs.byReverseWeight);
            parts.retainAll(parts.subList(0, params.maxPartCount));
        }
    }

    //---------------//
    // registerClefs //
    //---------------//
    /**
     * Register the clefs into SIG and update staff clef abscissa stop.
     *
     * @param clefSet collection of remaining candidates
     */
    private void registerClefs (Collection<ClefInter> clefSet)
    {
        // Sort clefs by decreasing grade
        final List<ClefInter> clefList = new ArrayList<>(clefSet);
        Collections.sort(clefList, Inters.byReverseGrade);

        for (int idx = 0; idx < clefList.size(); idx++) {
            final ClefInter inter = clefList.get(idx);

            // Unerased staff line chunks may shift the symbol in abscissa,
            // so use glyph centroid for a better positioning
            // For inter bounds, use font-based symbol bounds rather than glyph bounds
            //TODO: we could also check histogram right after clef end, looking for a low point?
            Rectangle clefBox = inter.getSymbolBounds(staff.getSpecificInterline());

            if (inter.getGlyph() != null) {
                final Shape shape = inter.getShape();
                final int size = MusicFont.getPointSize(sheet.getInterline());
                final MusicFamily family = sheet.getStub().getMusicFamily();
                final FontSymbol fs = shape.getFontSymbolByInterline(family, size);

                Point symbolCentroid = fs.symbol.getCentroid(clefBox);
                Point glyphCentroid = inter.getGlyph().getCentroid();
                int dx = glyphCentroid.x - symbolCentroid.x;
                int dy = glyphCentroid.y - symbolCentroid.y;
                logger.debug("Centroid translation dx:{} dy:{}", dx, dy);
                clefBox.translate(dx, 0);
                inter.setBounds(clefBox); // Force theoretical bounds as inter bounds!
                sig.addVertex(inter);
            }

            inter.setStaff(staff);

            if (idx == 0) {
                // Case of best clef
                Rectangle box = (inter.getGlyph() != null) ? inter.getGlyph().getBounds()
                        .intersection(clefBox) : clefBox;
                int end = (box.x + box.width) - 1;
                staff.setClefStop(end);
            }
        }

        sig.insertExclusions(clefList, Exclusion.ExclusionCause.OVERLAP);
    }

    //------------//
    // selectClef //
    //------------//
    /**
     * Make the final selection of best clef for this staff header.
     */
    private void selectClef ()
    {
        List<ClefInter> clefs = staff.getCompetingClefs(range.getStop());

        if (!clefs.isEmpty()) {
            for (Inter clef : clefs) {
                sig.computeContextualGrade(clef);
            }

            Collections.sort(clefs, Inters.byReverseBestGrade);

            // Pickup the first one as header clef
            ClefInter bestClef = clefs.get(0);

            if (bestClef.getGlyph() != null) {
                bestClef.setGlyph(sheet.getGlyphIndex().registerOriginal(bestClef.getGlyph()));
            }

            staff.getHeader().clef = bestClef;

            // Delete the other clef candidates
            for (Inter other : clefs.subList(1, clefs.size())) {
                other.remove();
            }
        }
    }

    //----------------//
    // setBrowseStart //
    //----------------//
    /**
     * Set the start abscissa for browsing.
     *
     * @param browseStart precise browse beginning abscissa (generally right after left bar line).
     */
    public void setBrowseStart (int browseStart)
    {
        range.browseStart = browseStart;
        range.browseStop = browseStart + params.maxClefEnd;
    }

    //----------//
    // toString //
    //----------//
    @Override
    public String toString ()
    {
        return "ClefBuilder#" + staff.getId();
    }

    //-------------//
    // ClefAdapter //
    //-------------//
    /**
     * Handles the integration between glyph clustering class and clef environment.
     * <p>
     * For each clef kind, we keep the best result found if any.
     */
    private class ClefAdapter
            extends GlyphCluster.AbstractAdapter
    {
        /** Best inter per clef kind. */
        private final Map<ClefKind, ClefInter> bestMap;

        ClefAdapter (SimpleGraph<Glyph, GlyphLink> graph,
                     Map<ClefKind, ClefInter> bestMap)
        {
            super(graph);
            this.bestMap = bestMap;
        }

        @Override
        public void evaluateGlyph (Glyph glyph,
                                   Set<Glyph> parts)
        {
            trials++;

            if (glyph.getId() == 0) {
                glyph = system.registerGlyph(glyph, null);
            }

            logger.debug("ClefAdapter evaluateGlyph on {}", glyph);

            Evaluation[] evals = classifier.evaluate(
                    glyph,
                    staff.getSpecificInterline(),
                    params.maxEvalRank,
                    Grades.clefMinGrade / Grades.intrinsicRatio,
                    null);

            // Allowed clefs shapes
            final EnumSet clefShapes = staff.isDrum() ? ONE_LINE_CLEF_SHAPES : HEADER_CLEF_SHAPES;
            for (Evaluation eval : evals) {
                final Shape shape = eval.shape;

                if (clefShapes.contains(shape)) {
                    final double grade = Grades.intrinsicRatio * eval.grade;
                    final Shape plain = plainOctave(shape, grade);
                    ClefKind kind = ClefInter.kindOf(glyph.getCenter2D(), plain, staff);
                    ClefInter bestInter = bestMap.get(kind);

                    if ((bestInter == null) || (bestInter.getGrade() < grade)) {
                        bestMap.put(kind, ClefInter.createValid(glyph, plain, grade, staff));
                    }
                }
            }
        }

        @Override
        public boolean isTooLarge (Rectangle bounds)
        {
            return bounds.height > params.maxGlyphHeight;
        }

        @Override
        public boolean isTooLight (int weight)
        {
            return weight < params.minGlyphWeight;
        }
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //--------//
    // Column //
    //--------//
    /**
     * Manages the system consistency for a column of ClefBuilder instances.
     */
    public static class Column
    {
        private final SystemInfo system;

        /** Map of clef builders. (one per staff) */
        private final Map<Staff, ClefBuilder> builders = new TreeMap<>(Staff.byId);

        /**
         * Create a Column.
         *
         * @param system the containing system
         */
        public Column (SystemInfo system)
        {
            this.system = system;
        }

        //---------------//
        // retrieveClefs //
        //---------------//
        /**
         * Retrieve the column of staves candidate clefs.
         *
         * @return the ending abscissa offset of clefs column WRT measure start
         */
        public int retrieveClefs ()
        {
            // Retrieve staff Header clefs
            int maxClefOffset = 0;

            for (Staff staff : system.getStaves()) {
                if (staff.isTablature()) {
                    continue;
                }

                int measureStart = staff.getHeaderStart();

                // Retrieve staff clef
                ClefBuilder builder = new ClefBuilder(staff);
                builder.setBrowseStart(measureStart);
                builders.put(staff, builder);
                builder.findClefs();

                final Integer clefStop = staff.getClefStop();

                if (clefStop != null) {
                    maxClefOffset = Math.max(maxClefOffset, clefStop - measureStart);
                } else if (!staff.isOneLineStaff()) {
                    logger.warn("Staff#{} no recognized header clef.", staff.getId());
                }
            }

            // Push StaffHeader
            return maxClefOffset;
        }

        //-------------//
        // selectClefs //
        //-------------//
        /**
         * Make final clef selection for each staff.
         */
        public void selectClefs ()
        {
            for (ClefBuilder builder : builders.values()) {
                builder.selectClef();
            }
        }
    }

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Scale.Fraction maxClefEnd = new Scale.Fraction(
                4.5,
                "Maximum x distance from measure start to end of clef");

        private final Scale.Fraction aboveStaff = new Scale.Fraction(
                3.0,
                "Top of lookup area above stave");

        private final Scale.Fraction belowStaff = new Scale.Fraction(
                3.25,
                "Bottom of lookup area below stave");

        private final Scale.Fraction beltMargin = new Scale.Fraction(
                0.15,
                "White margin within raw rectangle");

        private final Scale.Fraction xCoreMargin = new Scale.Fraction(
                0.2,
                "Horizontal margin around core rectangle");

        private final Scale.Fraction yCoreMargin = new Scale.Fraction(
                0.5,
                "Vertical margin around core rectangle");

        private final Constant.Integer maxPartCount = new Constant.Integer(
                "Glyphs",
                8,
                "Maximum number of parts considered for a clef");

        private final Scale.AreaFraction minPartWeight = new Scale.AreaFraction(
                0.01,
                "Minimum weight for a glyph part");

        private final Scale.Fraction maxPartGap = new Scale.Fraction(
                0.75,
                "Maximum distance between two parts of a single clef symbol");

        private final Scale.Fraction maxGlyphHeight = new Scale.Fraction(
                9.0,
                "Maximum height for clef glyph");

        private final Scale.AreaFraction minGlyphWeight = new Scale.AreaFraction(
                1.0,
                "Minimum weight for clef glyph");

        private final Constant.Integer maxEvalRank = new Constant.Integer(
                "none",
                3,
                "Maximum acceptable rank in clef evaluation");

        private final Constant.Ratio dottedClefGrade = new Constant.Ratio(
                0.7,
                "Grade of a bass clef found by its dots only");

        private final Scale.Fraction minDotSize = new Scale.Fraction(
                0.2,
                "Minimum width and height of a bass clef dot");

        private final Scale.Fraction maxDotSize = new Scale.Fraction(
                0.75,
                "Maximum width and height of a bass clef dot");





        private final Scale.Fraction maxDotShift = new Scale.Fraction(
                0.25,
                "Maximum distance of a bass clef dot from the middle of its space");

        private final Scale.Fraction maxDotDrift = new Scale.Fraction(
                0.1,
                "Maximum change in height of a bass clef dot across its width");

        private final Scale.Fraction maxBodyGap = new Scale.Fraction(
                1.0,
                "Maximum gap between a bass clef body and its dots");

        private final Constant.Double minBodyTopPitch = new Constant.Double(
                "pitch",
                -7.0,
                "Minimum pitch of the top of a bass clef body");

        private final Constant.Double maxBodyBottomPitch = new Constant.Double(
                "pitch",
                3.0,
                "Maximum pitch of the bottom of a bass clef body");

        private final Scale.Fraction minBodyHeight = new Scale.Fraction(
                2.0,
                "Minimum height of a bass clef body");

        private final Scale.Fraction minBodyWidth = new Scale.Fraction(
                1.0,
                "Minimum width of a bass clef body");

        private final Constant.Ratio minBodyWeightRatio = new Constant.Ratio(
                0.5,
                "Minimum weight of a bass clef body, as a ratio of the minimum clef weight");

        private final Constant.Ratio minRegisteredGrade = new Constant.Ratio(
                0.1,
                "Minimum grade for a staff header clef to be kept at all");

        private final Constant.Ratio minCClefGrade = new Constant.Ratio(
                0.65,
                "Minimum grade for a staff header C clef to be kept");

        private final Constant.Ratio minOctaveGrade = new Constant.Ratio(
                0.65,
                "Minimum grade for the octave mark of an octave-up header clef");
    }

    //------------//
    // Parameters //
    //------------//
    private static class Parameters
    {
        final int maxPartCount;

        final int maxEvalRank;

        // Sheet scale dependent
        //----------------------

        final int maxClefEnd;

        final int beltMargin;

        final int xCoreMargin; // staff?

        final int yCoreMargin; // staff?

        // Staff scale dependent
        //----------------------

        final int aboveStaff;

        final int belowStaff;

        final int minPartWeight;

        final double maxPartGap;

        final double maxGlyphHeight;

        final int minGlyphWeight;

        final int minDotSize;

        final int maxDotSize;




        final int maxDotShift;

        final double maxDotDrift;

        final int maxBodyGap;

        final int minBodyHeight;

        final int minBodyWidth;

        Parameters (Scale scale,
                    int staffSpecific)
        {
            maxPartCount = constants.maxPartCount.getValue();
            maxEvalRank = constants.maxEvalRank.getValue();

            {
                // Use sheet large interline scale
                final InterlineScale large = scale.getInterlineScale();
                maxClefEnd = large.toPixels(constants.maxClefEnd);
                beltMargin = large.toPixels(constants.beltMargin);
                xCoreMargin = large.toPixels(constants.xCoreMargin);
                yCoreMargin = large.toPixels(constants.yCoreMargin);
            }

            {
                // Use staff specific interline value
                final InterlineScale specific = scale.getInterlineScale(staffSpecific);
                aboveStaff = specific.toPixels(constants.aboveStaff);
                belowStaff = specific.toPixels(constants.belowStaff);
                minPartWeight = specific.toPixels(constants.minPartWeight);
                maxPartGap = specific.toPixelsDouble(constants.maxPartGap);
                maxGlyphHeight = specific.toPixelsDouble(constants.maxGlyphHeight);
                minGlyphWeight = specific.toPixels(constants.minGlyphWeight);
                minDotSize = specific.toPixels(constants.minDotSize);
                maxDotSize = specific.toPixels(constants.maxDotSize);
                maxDotShift = specific.toPixels(constants.maxDotShift);
                maxDotDrift = Math.max(2.0, specific.toPixelsDouble(constants.maxDotDrift));
                maxBodyGap = specific.toPixels(constants.maxBodyGap);
                minBodyHeight = specific.toPixels(constants.minBodyHeight);
                minBodyWidth = specific.toPixels(constants.minBodyWidth);
            }
        }
    }
}
