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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.imagej.Dataset;
import net.imagej.DatasetService;
import net.imagej.axis.Axes;
import net.imagej.axis.AxisType;
import net.imglib2.RandomAccess;
import net.imglib2.type.numeric.RealType;
import net.imagej.ops.OpService;

import java.util.Random;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.scijava.Context;
import org.scijava.app.StatusService;
import org.scijava.log.LogService;
import org.scijava.platform.PlatformService;
import org.scijava.plugin.Parameter;

import de.mpg.biochem.mars.image.commands.DNAFinderCommand;
import de.mpg.biochem.mars.table.MarsTable;
import de.mpg.biochem.mars.table.MarsTableService;
import de.mpg.biochem.mars.util.Gaussian2D;

public class DNAFinderCommandTest {

	private static final double TOLERANCE = 0.02;

	@Parameter
	protected Context context;

	@Parameter
	protected DatasetService datasetService;

	@Parameter
	protected LogService logService;

	protected Context createContext() {
		return new Context(DatasetService.class, StatusService.class,
			OpService.class, MarsTableService.class, PlatformService.class);
	}

	@SuppressWarnings("resource")
	@BeforeEach
	public void setUp() {
		createContext().inject(this);
	}

	@AfterEach
	public synchronized void cleanUp() {
		if (context != null) {
			context.dispose();
			context = null;
			datasetService = null;
			logService = null;
		}
	}

	@Test
	void findPeaksCommand() {
		final DNAFinderCommand peakFinder = new DNAFinderCommand();

		peakFinder.setContext(context);

		peakFinder.setDataset(simulateDataset());
		peakFinder.setRegion("whole image");
		peakFinder.setChannel(0);
		peakFinder.setGaussianSigma(1);
		peakFinder.setT(0);
		peakFinder.setUseDogFiler(true);
		peakFinder.setDogFilterRadius(1.8d);
		peakFinder.setThreshold(100);
		peakFinder.setMinimumDistance(4);
		peakFinder.setOptimalDNALength(20);
		peakFinder.setXDNAEndSearchRadius(2);
		peakFinder.setYDNAEndSearchRadius(5);
		peakFinder.setFilterByMedianIntensity(true);
		peakFinder.setMedianIntensityLowerBound(1000);
		peakFinder.setFilterByVariance(true);
		peakFinder.setVarianceUpperBound(50_000_000);
		peakFinder.setFit(true);
		peakFinder.setFitSecondOrder(true);
		peakFinder.setFitRadius(4);
		peakFinder.setAddToRoiManager(false);
		peakFinder.setGenerateDNATable(true);
		peakFinder.setProcessAllFrames(true);

		// Run the Command
		peakFinder.run();

		// Retrieve output from the command
		// peakCountTable = peakFinder.getPeakCountTable()

		MarsTable dnaTable = peakFinder.getDNATable();

		assertEquals(dnaTable.getValue("T", 0), 0);
		assertTrue(Math.abs(32 - dnaTable.getValue(DNASegment.X1, 0)) < TOLERANCE,
			"X1 is off by more than the tolerance. Should be 32 was " + dnaTable
				.getValue(DNASegment.X1, 0));
		assertTrue(Math.abs(15 - dnaTable.getValue(DNASegment.Y1, 0)) < TOLERANCE,
			"Y1 is off by more than the tolerance. Should be 15 was " + dnaTable
				.getValue(DNASegment.Y1, 0));
		assertTrue(Math.abs(32 - dnaTable.getValue(DNASegment.X2, 0)) < TOLERANCE,
			"X2 is off by more than the tolerance. Should be 32 was " + dnaTable
				.getValue(DNASegment.X2, 0));
		assertTrue(Math.abs(35 - dnaTable.getValue(DNASegment.Y2, 0)) < TOLERANCE,
			"Y2 is off by more than the tolerance. Should be 35 was " + dnaTable
				.getValue(DNASegment.Y2, 0));
		assertTrue(Math.abs(20 - dnaTable.getValue(DNASegment.LENGTH, 0)) < TOLERANCE,
			"length is off by more than the tolerance. Should be 20 was " + dnaTable
				.getValue(DNASegment.LENGTH, 0));

		assertEquals(dnaTable.getValue("T", 1), 0);
		assertTrue(Math.abs(10 - dnaTable.getValue(DNASegment.X1, 1)) < TOLERANCE,
			"x1 is off by more than the tolerance. Should be 10 was " + dnaTable
				.getValue(DNASegment.X1, 1));
		assertTrue(Math.abs(10 - dnaTable.getValue(DNASegment.Y1, 1)) < TOLERANCE,
			"y1 is off by more than the tolerance. Should be 10 was " + dnaTable
				.getValue(DNASegment.Y1, 1));
		assertTrue(Math.abs(10 - dnaTable.getValue(DNASegment.X2, 1)) < TOLERANCE,
			"x2 is off by more than the tolerance. Should be 10 was " + dnaTable
				.getValue(DNASegment.X2, 1));
		assertTrue(Math.abs(30 - dnaTable.getValue(DNASegment.Y2, 1)) < TOLERANCE,
			"y2 is off by more than the tolerance. Should be 30 was " + dnaTable
				.getValue(DNASegment.Y2, 1));
		assertTrue(Math.abs(20 - dnaTable.getValue(DNASegment.LENGTH, 1)) < TOLERANCE,
			"length is off by more than the tolerance. Should be 20 was " + dnaTable
				.getValue(DNASegment.LENGTH, 1));

		assertEquals(dnaTable.getValue("T", 2), 0);
		assertTrue(Math.abs(43 - dnaTable.getValue(DNASegment.X1, 2)) < TOLERANCE,
			"x1 is off by more than the tolerance. Should be 43 was " + dnaTable
				.getValue(DNASegment.X1, 2));
		assertTrue(Math.abs(20 - dnaTable.getValue(DNASegment.Y1, 2)) < TOLERANCE,
			"y1 is off by more than the tolerance. Should be 20 was " + dnaTable
				.getValue(DNASegment.Y1, 2));
		assertTrue(Math.abs(43 - dnaTable.getValue(DNASegment.X2, 2)) < TOLERANCE,
			"x2 is off by more than the tolerance. Should be 43 was " + dnaTable
				.getValue(DNASegment.X2, 2));
		assertTrue(Math.abs(40 - dnaTable.getValue(DNASegment.Y2, 2)) < TOLERANCE,
			"y2 is off by more than the tolerance. Should be 40 was " + dnaTable
				.getValue(DNASegment.Y2, 2));
		assertTrue(Math.abs(20 - dnaTable.getValue(DNASegment.LENGTH, 2)) < TOLERANCE,
			"length is off by more than the tolerance. Should be 20 was " + dnaTable
				.getValue(DNASegment.LENGTH, 2));

		assertEquals(dnaTable.getValue("T", 3), 1);
		assertTrue(Math.abs(32 - dnaTable.getValue(DNASegment.X1, 3)) < TOLERANCE,
			"x1 is off by more than the tolerance. Should be 32 was " + dnaTable
				.getValue(DNASegment.X1, 3));
		assertTrue(Math.abs(15 - dnaTable.getValue(DNASegment.Y1, 3)) < TOLERANCE,
			"y1 is off by more than the tolerance. Should be 15 was " + dnaTable
				.getValue(DNASegment.Y1, 3));
		assertTrue(Math.abs(32 - dnaTable.getValue(DNASegment.X2, 3)) < TOLERANCE,
			"x2 is off by more than the tolerance. Should be 32 was " + dnaTable
				.getValue(DNASegment.X2, 3));
		assertTrue(Math.abs(35 - dnaTable.getValue(DNASegment.Y2, 3)) < TOLERANCE,
			"y2 is off by more than the tolerance. Should be 35 was " + dnaTable
				.getValue(DNASegment.Y2, 3));
		assertTrue(Math.abs(20 - dnaTable.getValue(DNASegment.LENGTH, 3)) < TOLERANCE,
			"length is off by more than the tolerance. Should be 20 was " + dnaTable
				.getValue(DNASegment.LENGTH, 3));

		assertEquals(dnaTable.getValue("T", 4), 1);
		assertTrue(Math.abs(10 - dnaTable.getValue(DNASegment.X1, 4)) < TOLERANCE,
			"x1 is off by more than the tolerance. Should be 10 was " + dnaTable
				.getValue(DNASegment.X1, 4));
		assertTrue(Math.abs(10 - dnaTable.getValue(DNASegment.Y1, 4)) < TOLERANCE,
			"y1 is off by more than the tolerance. Should be 10 was " + dnaTable
				.getValue(DNASegment.Y1, 4));
		assertTrue(Math.abs(10 - dnaTable.getValue(DNASegment.X2, 4)) < TOLERANCE,
			"x2 is off by more than the tolerance. Should be 10 was " + dnaTable
				.getValue(DNASegment.X2, 4));
		assertTrue(Math.abs(30 - dnaTable.getValue(DNASegment.Y2, 4)) < TOLERANCE,
			"y2 is off by more than the tolerance. Should be 30 was " + dnaTable
				.getValue(DNASegment.Y2, 4));
		assertTrue(Math.abs(20 - dnaTable.getValue(DNASegment.LENGTH, 4)) < TOLERANCE,
			"length is off by more than the tolerance. Should be 20 was " + dnaTable
				.getValue(DNASegment.LENGTH, 4));

		assertEquals(dnaTable.getValue("T", 5), 1);
		assertTrue(Math.abs(43 - dnaTable.getValue(DNASegment.X1, 5)) < TOLERANCE,
			"x1 is off by more than the tolerance. Should be 43 was " + dnaTable
				.getValue(DNASegment.X1, 5));
		assertTrue(Math.abs(20 - dnaTable.getValue(DNASegment.Y1, 5)) < TOLERANCE,
			"y1 is off by more than the tolerance. Should be 20 was " + dnaTable
				.getValue(DNASegment.Y1, 5));
		assertTrue(Math.abs(43 - dnaTable.getValue(DNASegment.X2, 5)) < TOLERANCE,
			"x2 is off by more than the tolerance. Should be 43 was " + dnaTable
				.getValue(DNASegment.X2, 5));
		assertTrue(Math.abs(40 - dnaTable.getValue(DNASegment.Y2, 5)) < TOLERANCE,
			"y2 is off by more than the tolerance. Should be 40 was " + dnaTable
				.getValue(DNASegment.Y2, 5));
		assertTrue(Math.abs(20 - dnaTable.getValue(DNASegment.LENGTH, 5)) < TOLERANCE,
			"length is off by more than the tolerance. Should be 20 was " + dnaTable
				.getValue(DNASegment.LENGTH, 5));
	}

	/** Finds DNAs of any brightness with the same settings, but no spot pairs. */
	@Test
	void findsDNAsButNotSpotPairs() {
		for (double brightness : new double[] { 0.1, 1, 10 }) {
			final DNAFinderCommand finder = new DNAFinderCommand();
			finder.setContext(context);
			finder.setDataset(simulateDNAAndSpots(brightness));
			finder.setT(0);
			finder.setOptimalDNALength(30);
			finder.setGenerateDNATable(true);

			finder.run();
			final MarsTable table = finder.getDNATable();
			assertEquals(1, table.getRowCount(), "Brightness " + brightness);
			assertEquals(20, table.getValue(DNASegment.X1, 0), 0.5);
			assertEquals(15, table.getValue(DNASegment.Y1, 0), 0.5);
			assertEquals(45, table.getValue(DNASegment.Y2, 0), 0.5);
			assertTrue(table.getValue(DNASegment.CONTINUITY, 0) > 0.7);

			// The outer edges of the spots have the same distance.
			finder.setMinimumContinuity(0);
			finder.run();
			assertEquals(2, finder.getDNATable().getRowCount(), "Brightness " +
				brightness);
		}
	}

	/** Finds DNAs in any direction, starting with the end the angle points from. */
	@Test
	void findsDNAsAtAnyAngle() {
		for (double angle = 0; angle < 360; angle += 15) {
			final double dx = 15 * Math.cos(Math.toRadians(angle));
			final double dy = 15 * Math.sin(Math.toRadians(angle));
			final DNAFinderCommand finder = new DNAFinderCommand();
			finder.setContext(context);
			finder.setDataset(simulateDNA(35 - dx, 30 - dy, 35 + dx, 30 + dy));
			finder.setT(0);
			finder.setOptimalDNALength(30);
			finder.setAngle(angle);
			finder.setGenerateDNATable(true);

			finder.run();
			final MarsTable table = finder.getDNATable();
			assertEquals(1, table.getRowCount(), "Angle " + angle);
			assertEquals(35 - dx, table.getValue(DNASegment.X1, 0), 0.5);
			assertEquals(30 - dy, table.getValue(DNASegment.Y1, 0), 0.5);
			assertEquals(35 + dx, table.getValue(DNASegment.X2, 0), 0.5);
			assertEquals(30 + dy, table.getValue(DNASegment.Y2, 0), 0.5);
			assertTrue(table.getValue(DNASegment.CONTINUITY, 0) > 0.7);
			assertTrue(table.getValue(DNASegment.MEDIAN_INTENSITY, 0) > 1000);

			// Not across.
			finder.setAngle((angle + 90) % 360);
			finder.run();
			assertEquals(0, finder.getDNATable().getRowCount(), "Angle " + angle);
		}
	}

	private Dataset simulateDNA(final double x1, final double y1,
		final double x2, final double y2)
	{
		final Dataset dataset = datasetService.create(new long[] { 70, 60, 2 },
			"DNA", new AxisType[] { Axes.X, Axes.Y, Axes.TIME }, 16, false, false);
		final Random random = new Random(1);
		final RandomAccess<? extends RealType<?>> ra = dataset.getImgPlus()
			.randomAccess();
		for (int x = 0; x < 70; x++)
			for (int y = 0; y < 60; y++) {
				double value = 500 + 10 * random.nextGaussian();
				for (int i = 0; i <= 60; i++)
					value += new Gaussian2D(0, 400, x1 + (x2 - x1) * i / 60, y1 + (y2 -
						y1) * i / 60, 1.5).getValue(x, y);
				ra.setPositionAndGet(x, y, 0).setReal(value);
			}
		return dataset;
	}

	/**
	 * A DNA at X = 20 from Y = 15 to 45 and two spots at X = 50, with their outer
	 * edges at about the same Y.
	 */
	private Dataset simulateDNAAndSpots(final double brightness) {
		final Dataset dataset = datasetService.create(new long[] { 70, 60, 2 },
			"DNA and spots", new AxisType[] { Axes.X, Axes.Y, Axes.TIME }, 16, false,
			false);
		final Random random = new Random(1);
		final RandomAccess<? extends RealType<?>> ra = dataset.getImgPlus().randomAccess();
		final Gaussian2D[] spots = { new Gaussian2D(0, 3000, 50, 17, 1.5),
			new Gaussian2D(0, 3000, 50, 43, 1.5) };
		for (int x = 0; x < 70; x++)
			for (int y = 0; y < 60; y++) {
				double value = 500 + 10 * random.nextGaussian();
				// Points along the DNA, blurred.
				for (double yDNA = 15; yDNA <= 45; yDNA += 0.5)
					value += brightness * new Gaussian2D(0, 400, 20, yDNA, 1.5)
						.getValue(x, y);
				for (Gaussian2D spot : spots)
					value += brightness * spot.getValue(x, y);
				ra.setPositionAndGet(x, y, 0).setReal(value);
			}
		return dataset;
	}

	public Dataset simulateDataset() {
		long[] dim = { 50, 50, 2 };
		AxisType[] axes = { Axes.X, Axes.Y, Axes.TIME };
		Dataset dataset = datasetService.create(dim, "Simulated image with DNAs",
			axes, 16, false, false);

		for (int t = 0; t < dim[2]; t++)
			for (int x = 0; x < dim[0]; x++)
				for (int y = 0; y < dim[1]; y++) {
					dataset.getImgPlus().randomAccess().setPositionAndGet(x, y, t)
						.setReal(500 + dnaIntensity(10d, 10d, 30d, x, y) + dnaIntensity(32d,
							15d, 35d, x, y) + dnaIntensity(43d, 20d, 40d, x, y));
				}

		return dataset;
	}

	private double dnaIntensity(double x1x2, double y1, double y2, int x, int y) {
		if (y <= y1) {
			Gaussian2D top = new Gaussian2D(1000d, 3000d, x1x2, y1, 1.2d);
			return top.getValue(x, y);
		}
		else if (y < y2) {
			Gaussian2D middle = new Gaussian2D(1000d, 3000d, x1x2, y, 1.2d);
			return middle.getValue(x, y);
		}
		else {
			Gaussian2D bottom = new Gaussian2D(1000d, 3000d, x1x2, y2, 1.2d);
			return bottom.getValue(x, y);
		}
	}
}
