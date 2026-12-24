/*-
 * #%L
 * Molecule Archive Suite (Mars) - core data storage and processing algorithms.
 * %%
 * Copyright (C) 2018 - 2026 Karl Duderstadt
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */

package de.mpg.biochem.mars.image;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import net.imagej.ops.OpService;
import net.imglib2.Cursor;
import net.imglib2.Interval;
import net.imglib2.IterableInterval;
import net.imglib2.KDTree;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.RealRandomAccess;
import net.imglib2.algorithm.gauss3.Gauss3;
import net.imglib2.img.Img;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.interpolation.randomaccess.NLinearInterpolatorFactory;
import net.imglib2.neighborsearch.RadiusNeighborSearchOnKDTree;
import net.imglib2.roi.IterableRegion;
import net.imglib2.roi.Regions;
import net.imglib2.type.NativeType;
import net.imglib2.type.logic.BoolType;
import net.imglib2.type.numeric.RealType;
import net.imglib2.type.numeric.real.DoubleType;
import net.imglib2.type.numeric.real.FloatType;
import net.imglib2.view.Views;

import org.apache.commons.math3.stat.regression.SimpleRegression;
import org.scijava.table.DoubleColumn;

import de.mpg.biochem.mars.table.MarsTable;

public class DNAFinder<T extends RealType<T> & NativeType<T>> {

	// How much the length and tilt count when several DNAs could share an end.
	private static final double LENGTH_WEIGHT = 0.3;

	private final OpService opService;
	private boolean useDogFilter = true;
	private double dogFilterRadius = 1.8;
	private double gaussSigma = 2;
	private double threshold = 50;
	private int minimumDistance = 6;
	private boolean fit = false;
	private boolean fitSecondOrder = false;
	private int fitRadius = 3;
	private int optimalDNALength = 38;
	private int yDNAEndSearchRadius = 6;
	private int xDNAEndSearchRadius = 5;
	private boolean medianIntensityFilter = false;
	private int medianIntensityLowerBound = 0;
	private boolean varianceFilter = false;
	private int varianceUpperBound = 1_000_000;
	private boolean thresholdInNoiseUnits = false;
	private double minimumContinuity = 0;
	private double angle = 90;
	// The direction from the first end, called top, to the second, called bottom.
	private double directionX = 0, directionY = 1;

	public DNAFinder(OpService opService) {
		this.opService = opService;
	}
	
	@SuppressWarnings("unused")
	public List<DNASegment> findDNAs(RandomAccessibleInterval<T> img,
									 IterableRegion<BoolType> iterableRegion, int theT)
	{
		return findDNAs(img, iterableRegion, theT, 1);
	}
	
	public List<DNASegment> findDNAs(RandomAccessibleInterval<T> img,
		IterableRegion<BoolType> iterableRegion, int theT, int numThreads)
	{
		List<IterableRegion<BoolType>> regionList =
				new ArrayList<>();
		regionList.add(iterableRegion);
		return findDNAs(img, regionList, theT, numThreads);
	}

	@SuppressWarnings("unused")
	public List<DNASegment> findDNAs(RandomAccessibleInterval<T> img,
									 List<IterableRegion<BoolType>> iterableRegions, int theT)
	{
		return findDNAs(img, iterableRegions, theT, 1);
	}
	
	public List<DNASegment> findDNAs(RandomAccessibleInterval<T> img,
		List<IterableRegion<BoolType>> iterableRegions, int theT, int numThreads)
	{
		final Images images = new Images(img, numThreads);
		final List<DNASegment> segments = new ArrayList<>();
		for (IterableRegion<BoolType> region : iterableRegions) {
			final List<Peak> topPeaks, bottomPeaks;
			if (useDogFilter) {
				topPeaks = MarsImageUtils.findPeaks(Regions.sample(region,
					images.filtered), theT, images.threshold, minimumDistance, false);
				bottomPeaks = MarsImageUtils.findPeaks(Regions.sample(region,
					images.filtered), theT, images.threshold, minimumDistance, true);
			}
			else {
				topPeaks = MarsImageUtils.findPeaks(images.gradient, Regions.sample(
					region, img), theT, images.threshold, minimumDistance, false);
				bottomPeaks = MarsImageUtils.findPeaks(images.gradient, Regions.sample(
					region, img), theT, images.threshold, minimumDistance, true);
			}
			segments.addAll(findDNAs(images, topPeaks, bottomPeaks));
		}
		return segments;
	}

	@SuppressWarnings("unused")
	public List<DNASegment> findDNAs(RandomAccessibleInterval<T> img,
									 Interval interval, int theT, int numThreads)
	{
		final Images images = new Images(img, numThreads);
		final List<Peak> topPeaks, bottomPeaks;
		if (useDogFilter) {
			topPeaks = MarsImageUtils.findPeaks(images.filtered, interval, theT,
				images.threshold, minimumDistance, false);
			bottomPeaks = MarsImageUtils.findPeaks(images.filtered, interval, theT,
				images.threshold, minimumDistance, true);
		}
		else {
			topPeaks = MarsImageUtils.findPeaks(images.gradient, interval, theT,
				images.threshold, minimumDistance, false);
			bottomPeaks = MarsImageUtils.findPeaks(images.gradient, interval, theT,
				images.threshold, minimumDistance, true);
		}
		return findDNAs(images, topPeaks, bottomPeaks);
	}

	/** The image and those calculated from it. */
	private final class Images {

		final RandomAccessibleInterval<T> img;
		final Img<DoubleType> gradient;
		// Null without the DoG filter.
		final RandomAccessibleInterval<FloatType> filtered;
		// Null unless the ends are fit in it.
		Img<DoubleType> secondOrder = null;
		double median = 0;
		// For peaks in the filtered image, or else in the gradient.
		final double threshold;
		// Standard deviation of the noise of single pixels in the image.
		final double noise;

		Images(final RandomAccessibleInterval<T> img, final int numThreads) {
			this.img = img;
			final Img<DoubleType> input = opService.convert().float64(Views.iterable(
				img));
			gradient = calcGradient(input);
			filtered = useDogFilter ? MarsImageUtils.dogFilter(gradient,
				dogFilterRadius, numThreads) : null;
			noise = calcNoise(input);
			threshold = thresholdInNoiseUnits ? DNAFinder.this.threshold * noise *
				calcNoiseGain() : DNAFinder.this.threshold;

			if (!fitSecondOrder || !isVertical()) return;
			secondOrder = opService.create().img(input, new DoubleType());

			int[] secondDerivatives = { 0, 2 };
			double[] sigma2 = { 1, 1 };

			opService.filter().derivativeGauss(secondOrder, input,
				secondDerivatives, sigma2);

			median = opService.stats().median(secondOrder).getRealDouble();

			// Remove positive peaks in preparation for fitting negative peaks.
			Cursor<DoubleType> cursor2 = secondOrder.cursor();
			while (cursor2.hasNext()) {
				cursor2.fwd();
				if (cursor2.get().getRealDouble() > median) cursor2.get().set(median);
			}
		}
	}

	/** The derivative in the direction of the DNAs, positive at their top ends. */
	private Img<DoubleType> calcGradient(final Img<DoubleType> input) {
		final Img<DoubleType> gradient = opService.create().img(input,
			new DoubleType());
		if (isVertical()) {
			int[] derivatives = { 0, 1 };
			double[] sigma = { gaussSigma, gaussSigma };
			opService.filter().derivativeGauss(gradient, input, derivatives, sigma);
			return gradient;
		}
		// The filter above smooths less to the side than along the derivative. Those
		// in X and Y can only be combined to one in another direction if the
		// smoothing is the same in all directions.
		final Img<DoubleType> smooth = opService.create().img(input,
			new DoubleType());
		Gauss3.gauss(gaussSigma, Views.extendMirrorSingle(input), smooth);
		final RandomAccess<DoubleType> ra = Views.extendMirrorSingle(smooth)
			.randomAccess();
		final Cursor<DoubleType> cursor = gradient.localizingCursor();
		while (cursor.hasNext()) {
			cursor.fwd();
			ra.setPosition(cursor);
			ra.fwd(0);
			double dx = ra.get().get();
			ra.move(-2, 0);
			dx -= ra.get().get();
			ra.fwd(0);
			ra.fwd(1);
			double dy = ra.get().get();
			ra.move(-2, 1);
			dy -= ra.get().get();
			cursor.get().set((dx * directionX + dy * directionY) / 2);
		}
		return gradient;
	}

	private boolean isVertical() {
		return directionX == 0 && directionY == 1;
	}

	/**
	 * How much of the noise of single pixels is left in the image that is searched
	 * for peaks. Measuring the noise there does not work, because it can't be told
	 * from the DNAs if there are many.
	 */
	private double calcNoiseGain() {
		// What becomes of a single pixel.
		final int center = Math.max(16, (int) Math.ceil(6 * (gaussSigma +
			dogFilterRadius)));
		final Img<DoubleType> pixel = ArrayImgs.doubles(2 * center + 1, 2 * center +
			1);
		pixel.randomAccess().setPositionAndGet(center, center).set(1);
		final Img<DoubleType> gradient = calcGradient(pixel);
		final RandomAccessibleInterval<? extends RealType<?>> result = useDogFilter
			? MarsImageUtils.dogFilter(gradient, dogFilterRadius, 1) : gradient;
		double sum = 0;
		for (RealType<?> value : Views.flatIterable(result))
			sum += value.getRealDouble() * value.getRealDouble();
		return Math.sqrt(sum);
	}

	/** Standard deviation of the noise of single pixels. */
	private static double calcNoise(final Img<DoubleType> img) {
		if (img.dimension(1) < 2) return 0;
		// From the differences between rows, which hardly depend on structures.
		final IterableInterval<DoubleType> pixels = Views.flatIterable(Views
			.interval(img, new long[] { img.min(0), img.min(1) }, new long[] { img
				.max(0), img.max(1) - 1 }));
		// Enough for a good estimate. Odd, to use all columns of images with an even
		// width.
		final long step = pixels.size() / 600_000 * 2 + 1;
		final double[] values = new double[(int) (pixels.size() / step + 1)];
		int n = 0;
		long i = 0;
		final Cursor<DoubleType> cursor = pixels.localizingCursor();
		final RandomAccess<DoubleType> next = img.randomAccess();
		while (cursor.hasNext()) {
			final double value = cursor.next().get();
			if (i++ % step != 0) continue;
			next.setPosition(cursor);
			next.fwd(1);
			final double difference = Math.abs(next.get().get() - value);
			// Exactly zero where images are filled up, for example after alignment.
			if (difference > 0) values[n++] = difference;
		}
		if (n == 0) return 0;
		Arrays.sort(values, 0, n);
		// The median ignores the few large differences at structures.
		return 1.4826 * values[n / 2] / Math.sqrt(2);
	}

	/** Links the ends to DNAs. */
	private List<DNASegment> findDNAs(final Images images, List<Peak> topPeaks,
		List<Peak> bottomPeaks)
	{
		if (topPeaks.isEmpty() || bottomPeaks.isEmpty()) return new ArrayList<>();

		if (fit) {
			topPeaks = MarsImageUtils.fitPeaks(images.gradient, images.gradient,
				topPeaks, fitRadius, dogFilterRadius, false, 0);
			bottomPeaks = MarsImageUtils.fitPeaks(images.gradient, images.gradient,
				bottomPeaks, fitRadius, dogFilterRadius, true, 0);
			if (topPeaks.isEmpty() || bottomPeaks.isEmpty())
				return new ArrayList<>();
		}
		// make sure they are all valid
		// then we can remove them as we go.
		for (Peak bottomPeak : bottomPeaks) bottomPeak.setValid(true);

		final List<DNASegment> segments = minimumContinuity > 0 ? linkContinuous(
			images, topPeaks, bottomPeaks) : linkNearest(images, topPeaks,
				bottomPeaks);
		if (fit && images.secondOrder != null) for (DNASegment segment : segments)
			fitSecondOrder(images, segment);
		return segments;
	}

	private Peak getExpectedBottom(final Peak top) {
		return new Peak(top.getX() + optimalDNALength * directionX, top.getY() +
			optimalDNALength * directionY, 0, 0, 0, 0);
	}

	/** Distance between two ends in the direction of the DNAs. */
	private double along(final Peak top, final Peak bottom) {
		return (bottom.getX() - top.getX()) * directionX + (bottom.getY() - top
			.getY()) * directionY;
	}

	/** Distance between two ends to the side. */
	private double across(final Peak top, final Peak bottom) {
		return (bottom.getX() - top.getX()) * directionY - (bottom.getY() - top
			.getY()) * directionX;
	}

	/** Links each top end to the bottom end nearest to the expected position. */
	private List<DNASegment> linkNearest(final Images images,
		final List<Peak> topPeaks, final List<Peak> bottomPeaks)
	{
		final List<DNASegment> segments = new ArrayList<>();
		final RadiusNeighborSearchOnKDTree<Peak> radiusSearch =
				new RadiusNeighborSearchOnKDTree<>(new KDTree<>(bottomPeaks,
						bottomPeaks));
		final RandomAccess<T> ra = Views.extendMirrorSingle(images.img)
			.randomAccess();
		for (Peak p : topPeaks) {
			radiusSearch.search(getExpectedBottom(p), yDNAEndSearchRadius, true);
			if (radiusSearch.numNeighbors() == 0) continue;
			final Peak bottomEdge = radiusSearch.getSampler(0).get();
			if (Math.abs(across(p, bottomEdge)) >= xDNAEndSearchRadius ||
				!bottomEdge.isValid()) continue;
			final DNASegment segment = new DNASegment(p.getX(), p.getY(), bottomEdge
				.getX(), bottomEdge.getY());
			calcSegmentProperties(ra, segment);
			segment.setContinuity(calcContinuity(images, segment));
			if (!passesFilters(segment)) continue;
			segments.add(segment);
			bottomEdge.setValid(false);
		}
		return segments;
	}

	/**
	 * Links ends that have signal all the way between them, the best ones first.
	 * Each end is used once.
	 */
	private List<DNASegment> linkContinuous(final Images images,
		final List<Peak> topPeaks, final List<Peak> bottomPeaks)
	{
		final RadiusNeighborSearchOnKDTree<Peak> radiusSearch =
			new RadiusNeighborSearchOnKDTree<>(new KDTree<>(bottomPeaks,
				bottomPeaks));
		final double radius = Math.hypot(xDNAEndSearchRadius, yDNAEndSearchRadius);
		final List<Link> links = new ArrayList<>();
		for (Peak top : topPeaks) {
			radiusSearch.search(getExpectedBottom(top), radius, false);
			for (int i = 0; i < radiusSearch.numNeighbors(); i++) {
				final Peak bottom = radiusSearch.getSampler(i).get();
				if (Math.abs(across(top, bottom)) > xDNAEndSearchRadius || Math.abs(
					along(top, bottom) - optimalDNALength) > yDNAEndSearchRadius)
					continue;
				final DNASegment segment = new DNASegment(top.getX(), top.getY(), bottom
					.getX(), bottom.getY());
				segment.setContinuity(calcContinuity(images, segment));
				if (segment.getContinuity() >= minimumContinuity) links.add(new Link(
					top, bottom, segment, segment.getContinuity() - LENGTH_WEIGHT *
						radiusSearch.getDistance(i) / Math.max(radius, 1)));
			}
		}
		links.sort(Comparator.comparingDouble((Link link) -> link.score)
			.reversed());

		final List<DNASegment> segments = new ArrayList<>();
		final Set<Peak> used = Collections.newSetFromMap(new IdentityHashMap<>());
		final RandomAccess<T> ra = Views.extendMirrorSingle(images.img)
			.randomAccess();
		for (Link link : links) {
			if (used.contains(link.top) || used.contains(link.bottom)) continue;
			calcSegmentProperties(ra, link.segment);
			if (!passesFilters(link.segment)) continue;
			used.add(link.top);
			used.add(link.bottom);
			segments.add(link.segment);
		}
		return segments;
	}

	/** Two ends that may belong to the same DNA. */
	private static final class Link {

		final Peak top, bottom;
		final DNASegment segment;
		// Higher is better.
		final double score;

		Link(final Peak top, final Peak bottom, final DNASegment segment,
			final double score)
		{
			this.top = top;
			this.bottom = bottom;
			this.segment = segment;
			this.score = score;
		}
	}

	private boolean passesFilters(final DNASegment segment) {
		if (varianceFilter && varianceUpperBound < segment.getVariance())
			return false;
		return !medianIntensityFilter || medianIntensityLowerBound <= segment
			.getMedianIntensity();
	}

	/**
	 * Tells a DNA from two spots: the signal of the weakest part between the ends
	 * relative to the signal at the ends, with the background on both sides
	 * subtracted. Does not depend on the brightness.
	 *
	 * @return from 0, for a gap, to 1, if it is nowhere weaker than at the ends.
	 */
	private double calcContinuity(final Images images,
		final DNASegment segment)
	{
		final RealRandomAccess<T> ra = Views.interpolate(Views.extendMirrorSingle(
			images.img), new NLinearInterpolatorFactory<>()).realRandomAccess();
		final double x1 = segment.getX1(), y1 = segment.getY1();
		final int n = (int) Math.round((segment.getX2() - x1) * directionX +
			(segment.getY2() - y1) * directionY) + 1;
		if (n < 8) return 0;
		final double dx = (segment.getX2() - x1) / (n - 1);
		final double dy = (segment.getY2() - y1) / (n - 1);
		// Far enough from the line to miss its blurred signal.
		final double side = Math.max(3, 2.5 * gaussSigma);

		final double[] signal = new double[n];
		for (int i = 0; i < n; i++) {
			final double x = x1 + i * dx, y = y1 + i * dy;
			final double line = (value(ra, x, y, -1) + value(ra, x, y, 0) + value(ra,
				x, y, 1)) / 3;
			final double left = (value(ra, x, y, -side) + value(ra, x, y, -side -
				1)) / 2;
			final double right = (value(ra, x, y, side) + value(ra, x, y, side +
				1)) / 2;
			// There may be another DNA on one side.
			signal[i] = line - Math.min(left, right);
		}
		final double[] smooth = new double[n];
		for (int i = 1; i < n - 1; i++)
			smooth[i] = (signal[i - 1] + signal[i] + signal[i + 1]) / 3;

		// The weaker end, as there can be something bright at the other one.
		final double ends = Math.min(smooth[1] + smooth[2] + smooth[3], smooth[n -
			2] + smooth[n - 3] + smooth[n - 4]) / 3;
		if (ends <= images.noise) return 0;

		// Without the blurred signal of spots at the ends.
		final int margin = Math.min((int) Math.round(side), n / 4);
		final double[] body = Arrays.copyOfRange(smooth, margin, n - margin);
		Arrays.sort(body);
		final int weakest = Math.max(1, body.length / 5);
		final double weak = Arrays.stream(body, 0, weakest).average().orElse(0);
		return Math.max(0, Math.min(1, weak / ends));
	}

	/** The value at a distance to the side of a position on a DNA. */
	private <R extends RealType<R>> double value(final RealRandomAccess<R> ra,
		final double x, final double y, final double side)
	{
		ra.setPosition(x + side * directionY, 0);
		ra.setPosition(y - side * directionX, 1);
		return ra.get().getRealDouble();
	}

	/** Moves the ends to those of the second derivative, if they are close. */
	private void fitSecondOrder(final Images images, final DNASegment segment) {
		List<Peak> top = new ArrayList<>();
		top.add(new Peak(segment.getX1(), segment.getY1() + 1));
		top = MarsImageUtils.fitPeaks(images.secondOrder, images.secondOrder, top,
			fitRadius, dogFilterRadius, images.median, true);

		List<Peak> bottom = new ArrayList<>();
		bottom.add(new Peak(segment.getX2(), segment.getY2() - 1));
		bottom = MarsImageUtils.fitPeaks(images.secondOrder, images.secondOrder,
			bottom, fitRadius, dogFilterRadius, images.median, true);

		if (top.size() > 0 && distance(top.get(0).getX(), top.get(0).getY(), segment
			.getX1() + 1, segment.getY1() + 1) < fitRadius)
		{
			segment.setX1(top.get(0).getX());
			segment.setY1(top.get(0).getY());
		}

		if (bottom.size() > 0 && distance(bottom.get(0).getX(), bottom.get(0)
			.getY(), segment.getX2() - 1, segment.getY2() - 1) < fitRadius)
		{
			segment.setX2(bottom.get(0).getX());
			segment.setY2(bottom.get(0).getY());
		}
	}

	private static double distance(double x1, double y1, double x2, double y2) {
		return Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1));
	}

	private void calcSegmentProperties(RandomAccess<T> ra, DNASegment segment) {
		final DoubleColumn col = isVertical()
			? getVerticalProfile(ra, segment) : getProfile(ra, segment);

		MarsTable table = new MarsTable();
		table.add(col);

		segment.setVariance(table.variance("col"));
		segment.setMedianIntensity((int) table.median("col"));
	}

	private DoubleColumn getProfile(final RandomAccess<T> ra,
		final DNASegment segment)
	{
		final double dx = segment.getX2() - segment.getX1();
		final double dy = segment.getY2() - segment.getY1();
		final int steps = (int) Math.max(1, Math.round(Math.max(Math.abs(dx), Math
			.abs(dy))));
		final DoubleColumn col = new DoubleColumn("col");
		for (int i = 0; i <= steps; i++)
			col.add(ra.setPositionAndGet(Math.round(segment.getX1() + dx * i / steps),
				Math.round(segment.getY1() + dy * i / steps)).getRealDouble());
		return col;
	}

	/** One pixel for each Y, rounded as always. */
	private DoubleColumn getVerticalProfile(final RandomAccess<T> ra,
		final DNASegment segment)
	{
		int x1 = (int) segment.getX1();
		int y1 = (int) segment.getY1();

		int x2 = (int) segment.getX2();
		int y2 = (int) segment.getY2();

		SimpleRegression linearFit = new SimpleRegression(true);
		linearFit.addData(x1, y1);
		linearFit.addData(x2, y2);

		// y = A + Bx
		double A = linearFit.getIntercept();
		double B = linearFit.getSlope();

		DoubleColumn col = new DoubleColumn("col");
		for (int y = y1; y <= y2; y++) {
			int x;
			// intercept doesn't exist.
			if (x1 == x2) x = x1;
			else x = (int) ((y - A) / B);

			col.add(ra.setPositionAndGet(x, y).getRealDouble());
		}
		return col;
	}

	public void setGaussianSigma(double gaussSigma) {
		this.gaussSigma = gaussSigma;
	}

	public double getGaussianSigma() {
		return gaussSigma;
	}

	public void setUseDogFiler(boolean useDogFilter) {
		this.useDogFilter = useDogFilter;
	}

	public void setDogFilterRadius(double dogFilterRadius) {
		this.dogFilterRadius = dogFilterRadius;
	}

	public void setThreshold(double threshold) {
		this.threshold = threshold;
	}

	public double getThreshold() {
		return threshold;
	}

	/**
	 * True to give the threshold as a multiple of the noise the image has where
	 * it is searched for the ends,
	 * so that the same one can be used for images of different brightness.
	 */
	public void setThresholdInNoiseUnits(boolean thresholdInNoiseUnits) {
		this.thresholdInNoiseUnits = thresholdInNoiseUnits;
	}

	public boolean isThresholdInNoiseUnits() {
		return thresholdInNoiseUnits;
	}

	/**
	 * Only finds DNAs that have signal all the way between their ends, from 0 for
	 * a gap to 1 for no part weaker than the ends. 0.5 is a good value to tell
	 * DNAs from two spots. If this is set, the best of all possible DNAs that share
	 * an end is used. With 0, the default, ends are linked by distance alone.
	 */
	public void setMinimumContinuity(double minimumContinuity) {
		this.minimumContinuity = minimumContinuity;
	}

	public double getMinimumContinuity() {
		return minimumContinuity;
	}

	public void setMinimumDistance(int minimumDistance) {
		this.minimumDistance = minimumDistance;
	}

	public int getMinimumDistance() {
		return minimumDistance;
	}

	public void setOptimalDNALength(int optimalDNALength) {
		this.optimalDNALength = optimalDNALength;
	}

	public int getOptimalDNALength() {
		return optimalDNALength;
	}

	/**
	 * Direction of the DNAs in degrees, from the first to the second end: 0 is to
	 * the right in the image, 90, the default, down, 180 to the left and 270 up.
	 */
	public void setAngle(final double angle) {
		this.angle = angle;
		directionX = round(Math.cos(Math.toRadians(angle)));
		directionY = round(Math.sin(Math.toRadians(angle)));
	}

	public double getAngle() {
		return angle;
	}

	/** Exact values for multiples of 90 degrees. */
	private static double round(final double value) {
		final double rounded = Math.rint(value);
		return Math.abs(value - rounded) < 1e-12 ? rounded : value;
	}

	/** How much shorter or longer DNAs can be, in their direction. */
	public void setYDNAEndSearchRadius(int yDNAEndSearchRadius) {
		this.yDNAEndSearchRadius = yDNAEndSearchRadius;
	}

	public int getYDNAEndSearchRadius() {
		return yDNAEndSearchRadius;
	}

	/** How far the second end can be to the side of the direction of the DNAs. */
	public void setXDNAEndSearchRadius(int xDNAEndSearchRadius) {
		this.xDNAEndSearchRadius = xDNAEndSearchRadius;
	}

	public int getXDNAEndSearchRadius() {
		return xDNAEndSearchRadius;
	}

	public void setFilterByVariance(boolean varianceFilter) {
		this.varianceFilter = varianceFilter;
	}

	public boolean getFilterByVariance() {
		return this.varianceFilter;
	}

	public int getVarianceUpperBound() {
		return varianceUpperBound;
	}

	public void setVarianceUpperBound(int varianceUpperBound) {
		this.varianceUpperBound = varianceUpperBound;
	}

	public void setFilterByMedianIntensity(boolean medianIntensityFilter) {
		this.medianIntensityFilter = medianIntensityFilter;
	}

	public boolean getFilterByMedianIntensity() {
		return medianIntensityFilter;
	}

	public void setMedianIntensityLowerBound(int medianIntensityLowerBound) {
		this.medianIntensityLowerBound = medianIntensityLowerBound;
	}

	public int getMedianIntensityLowerBound() {
		return medianIntensityLowerBound;
	}

	public void setFit(boolean fit) {
		this.fit = fit;
	}

	public boolean getFit() {
		return fit;
	}

	/** Only used for vertical DNAs, with an angle of 90 degrees. */
	public void setFitSecondOrder(boolean fitSecondOrder) {
		this.fitSecondOrder = fitSecondOrder;
	}

	public boolean getFitSecondOrder() {
		return fitSecondOrder;
	}

	public void setFitRadius(int fitRadius) {
		this.fitRadius = fitRadius;
	}

	public int getFitRadius() {
		return fitRadius;
	}
}
