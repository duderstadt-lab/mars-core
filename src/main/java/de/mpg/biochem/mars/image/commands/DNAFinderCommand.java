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

package de.mpg.biochem.mars.image.commands;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.Window;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.swing.JDialog;
import javax.swing.SwingUtilities;

import net.imagej.Dataset;
import net.imagej.ImgPlus;
import net.imagej.axis.Axes;
import net.imagej.display.ImageDisplay;
import org.scijava.Initializable;
import net.imagej.ops.OpService;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.roi.IterableRegion;
import net.imglib2.roi.RealMask;
import net.imglib2.type.NativeType;
import net.imglib2.type.logic.BoolType;
import net.imglib2.type.numeric.RealType;

import org.decimal4j.util.DoubleRounder;
import org.scijava.ItemIO;
import org.scijava.ItemVisibility;
import org.scijava.app.StatusService;
import org.scijava.command.Command;
import org.scijava.command.DynamicCommand;
import org.scijava.command.Previewable;
import org.scijava.convert.ConvertService;
import org.scijava.log.LogService;
import org.scijava.menu.MenuConstants;
import org.scijava.module.MutableModuleItem;
import org.scijava.platform.PlatformService;
import org.scijava.plugin.Menu;
import org.scijava.plugin.Parameter;
import org.scijava.plugin.Plugin;
import org.scijava.table.DoubleColumn;
import org.scijava.ui.DialogPrompt.MessageType;
import org.scijava.ui.DialogPrompt.OptionType;
import org.scijava.ui.UIService;
import org.scijava.widget.Button;
import org.scijava.widget.ChoiceWidget;
import org.scijava.widget.NumberWidget;

import de.mpg.biochem.mars.image.DNAFinder;
import de.mpg.biochem.mars.image.DNASegment;
import de.mpg.biochem.mars.image.MarsImageUtils;
import de.mpg.biochem.mars.table.MarsTable;
import de.mpg.biochem.mars.table.MarsTableService;
import de.mpg.biochem.mars.util.LogBuilder;
import de.mpg.biochem.mars.util.MarsMath;
import de.mpg.biochem.mars.util.MarsUtil;
import ij.ImagePlus;
import ij.gui.Line;
import ij.gui.Overlay;
import ij.gui.Roi;
import ij.plugin.frame.RoiManager;

/**
 * This command finds the location of DNA molecules that are aligned in one
 * direction, by default vertically.
 * <p>
 * The gradient of the image in this direction is calculated and a DoG filter is
 * applied.
 * The resulting image is searched for pairs of positive and negative peaks.
 * Aligned pairs within the ranges provided that have signal all the
 * way between them are considered DNA molecules. The ends are fit with subpixel
 * accuracy.
 * </p>
 * <p>
 * This command can report the number of molecules, a table with a position list,
 * or line ROIs added to the RoiManager. Line ROIs can then be used to create
 * a DnaMoleculeArchive using the {@link de.mpg.biochem.mars.molecule.commands.BuildDnaArchiveCommand}.
 * </p>
 *
 * @author Karl Duderstadt
 */
@Plugin(type = Command.class, label = "DNA Finder", menu = { @Menu(
	label = MenuConstants.PLUGINS_LABEL, weight = MenuConstants.PLUGINS_WEIGHT,
	mnemonic = MenuConstants.PLUGINS_MNEMONIC), @Menu(label = "Mars",
		weight = MenuConstants.PLUGINS_WEIGHT, mnemonic = 'm'), @Menu(
			label = "Image", weight = 1, mnemonic = 'i'), @Menu(label = "DNA Finder",
				weight = 2, mnemonic = 'd') })
public class DNAFinderCommand extends DynamicCommand implements Command,
	Initializable, Previewable
{

	/**
	 * SERVICES
	 */
	@Parameter
	private LogService logService;

	@Parameter
	private OpService opService;

	@Parameter
	private UIService uiService;

	@Parameter
	private StatusService statusService;

	@Parameter
	private MarsTableService marsTableService;

	@Parameter
	private ConvertService convertService;

	@Parameter
	private PlatformService platformService;

	/**
	 * IMAGE
	 */
	@Parameter(label = "Image to search for DNAs")
	private ImageDisplay imageDisplay;

	/**
	 * ROI
	 */
	@Parameter(required = false)
	private RoiManager roiManager;

	/**
	 * INPUT SETTINGS
	 */

	@Parameter(visibility = ItemVisibility.MESSAGE, style = "groupLabel",
		persist = false)
	private String inputGroup = "Input";

	@Parameter(visibility = ItemVisibility.MESSAGE,
		style = "group:Input, align:center", persist = false)
	private String inputDetails = "Images with DNA molecules aligned in one direction";

	@Parameter(visibility = ItemVisibility.MESSAGE, style = "image, group:Input",
		persist = false)
	private String inputFigure = "DNAImageInput.png";

	@Parameter(visibility = ItemVisibility.MESSAGE,
		style = "group:Input, align:center", persist = false)
	private String imageName = "name";

	@Parameter(label = "Region",
		style = ChoiceWidget.RADIO_BUTTON_VERTICAL_STYLE + ", group:Input",
		choices = { "whole image", "ROI from image", "ROIs from manager" })
	private String region = "whole image";

	@Parameter(label = "Channel", choices = { "a", "b", "c" },
		style = "group:Input", persist = false)
	private String channel = "0";

	/**
	 * FINDER SETTINGS
	 */

	@Parameter(visibility = ItemVisibility.MESSAGE, style = "groupLabel")
	private String findGroup = "Find";

	@Parameter(label = "DNA length (pixels)", min = "1", style = "group:Find")
	private int optimalDNALength = 38;

	@Parameter(label = "Angle (degrees)", min = "0", max = "360",
		description = "Direction from the start to the end of the DNAs: 0 is right, 90 is down, 180 is left, 270 is up",
		style = "group:Find")
	private double angle = 90;

	@Parameter(label = "Use line selection",
		description = "Uses the length and angle of a line drawn along a DNA",
		style = "group:Find", callback = "useLineSelection", persist = false)
	private Button lineSelectionButton;

	@Parameter(label = "Length tolerance (pixels)", min = "0",
		description = "DNAs can be this much shorter or longer",
		style = "group:Find")
	private int yDNAEndSearchRadius = 6;

	@Parameter(label = "Threshold (x noise)", min = "0.5", stepSize = "0.5",
		description = "How clearly the ends have to stand out from the noise in the image. Lower it to find dimmer DNAs.",
		style = "group:Find")
	private double noiseThreshold = 5;

	@Parameter(label = "Continuity", min = "0", max = "1", stepSize = "0.05",
		description = "Signal of the weakest part of a DNA relative to its ends. Raise it to leave out pairs of spots, 0 accepts all pairs.",
		style = NumberWidget.SLIDER_STYLE + ", group:Find")
	private double minimumContinuity = 0.5;

	/**
	 * ADVANCED SETTINGS
	 */
	@Parameter(visibility = ItemVisibility.MESSAGE, style = "groupLabel")
	private String advancedGroup = "Advanced";

	@Parameter(label = "Maximum tilt (pixels)", min = "0",
		description = "How far the ends of a DNA can deviate to the side of its direction",
		style = "group:Advanced")
	private int maximumTilt = 3;

	@Parameter(label = "DNA separation (pixels)", min = "1",
		description = "Smallest distance between the ends of different DNAs",
		style = "group:Advanced")
	private int minimumDistance = 6;

	@Parameter(label = "Gaussian Smoothing Sigma", style = "group:Advanced")
	private double gaussSigma = 2;

	@Parameter(label = "DoG radius", style = "group:Advanced")
	private double dogFilterRadius = 2;

	@Parameter(label = "Fit radius", min = "1",
		description = "Size of the region used to fit the ends",
		style = "group:Advanced")
	private int fitRadius = 4;

	/**
	 * SETTINGS OF EARLIER VERSIONS, not in the dialog. Macros and scripts that set
	 * the threshold in pixel values get the same results as before: only then are
	 * these settings used, and the continuity is not.
	 */
	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		required = false)
	private double threshold = 0;

	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		required = false)
	private boolean useDogFilter = true;

	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		required = false)
	private int xDNAEndSearchRadius = 5;

	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		required = false)
	private boolean medianIntensityFilter = false;

	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		required = false)
	private int medianIntensityLowerBound = 0;

	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		required = false)
	private boolean varianceFilter = false;

	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		required = false)
	private int varianceUpperBound = 1_000_000;

	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		required = false)
	private boolean fit = false;

	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		required = false)
	private boolean fitSecondOrder = false;

	/**
	 * OUTPUT SETTINGS
	 */
	@Parameter(visibility = ItemVisibility.MESSAGE, style = "groupLabel")
	private String outputGroup = "Output";

	@Parameter(label = "Generate DNA count table", style = "group:Output")
	private boolean generateDNACountTable;

	@Parameter(label = "Generate DNA table", style = "group:Output")
	private boolean generateDNATable;

	@Parameter(label = "Add to ROI Manager", style = "group:Output")
	private boolean addToRoiManger;

	@Parameter(label = "Process all frames", style = "group:Output")
	private boolean allFrames;

	@Parameter(label = "Threads", required = false, min = "1", max = "120",
		style = "group:Output")
	private int nThreads = Runtime.getRuntime().availableProcessors();

	/**
	 * PREVIEW SETTINGS
	 */

	@Parameter(visibility = ItemVisibility.MESSAGE, style = "groupLabel")
	private String previewGroup = "Preview";

	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		callback = "previewChanged", style = "group:Preview")
	private boolean preview = false;

	@Parameter(label = "Label", style = ChoiceWidget.RADIO_BUTTON_VERTICAL_STYLE +
		", group:Preview", choices = { "Continuity", "Median intensity",
			"Variance intensity" })
	private String previewLabelType;

	@Parameter(visibility = ItemVisibility.MESSAGE, style = "group:Preview")
	private String tDNACount = "count: 0";

	@Parameter(label = "T", min = "0", style = NumberWidget.SCROLL_BAR_STYLE +
		", group:Preview", persist = false)
	private int theT;

	@Parameter(label = "Timeout (s)", style = "group:Preview")
	private int previewTimeout = 10;

	@Parameter(label = "Help",
		description = "View a web page detailing DNA Finder options",
		callback = "openWebPage", persist = false)
	private Button openWebPage;

	/**
	 * OUTPUTS
	 */
	@Parameter(label = "DNA Count", type = ItemIO.OUTPUT)
	private MarsTable dnaCount;

	@Parameter(label = "DNA Table", type = ItemIO.OUTPUT)
	private MarsTable dnaTable;

	// A map with peak lists for each slice for an image stack
	private ConcurrentMap<Integer, List<DNASegment>> dnaStack;

	private boolean swapZandT = false;

	private Roi[] rois;
	private Roi imageRoi;

	private Dataset dataset;
	private ImagePlus image;

	@Override
	public void initialize() {
		if (imageDisplay != null) {
			dataset = (Dataset) imageDisplay.getActiveView().getData();
			image = convertService.convert(imageDisplay, ImagePlus.class);
		}
		else if (dataset == null) return;

		if (image.getRoi() != null) imageRoi = image.getRoi();

		if (dataset != null) {
			final MutableModuleItem<String> imageNameItem = getInfo().getMutableInput(
				"imageName", String.class);
			imageNameItem.setValue(this, dataset.getName());
		}

		final MutableModuleItem<String> channelItems = getInfo().getMutableInput(
			"channel", String.class);
		long channelCount = dataset.getChannels();
		ArrayList<String> channels = new ArrayList<>();
		for (int ch = 1; ch <= channelCount; ch++)
			channels.add(String.valueOf(ch - 1));
		channelItems.setChoices(channels);
		channelItems.setValue(this, String.valueOf(image.getChannel() - 1));

		final MutableModuleItem<Integer> preFrame = getInfo().getMutableInput(
			"theT", Integer.class);
		if (image.getNFrames() < 2 && image.getZ() > 1) {
			preFrame.setValue(this, image.getSlice() - 1);
			preFrame.setMaximumValue(image.getStackSize() - 1);
			swapZandT = true;
		}
		else {
			preFrame.setValue(this, image.getFrame() - 1);
			preFrame.setMaximumValue(image.getNFrames() - 1);
		}
	}

	@Override
	public void run() {
		if (dataset == null && image != null) dataset = convertService.convert(
			image, Dataset.class);

		if (dataset == null) return;

		if (dataset.dimension(dataset.dimensionIndex(Axes.TIME)) < 2) swapZandT =
			true;

		if (image != null && imageRoi == null && image.getRoi() != null) imageRoi =
			image.getRoi();

		if (region.equals("ROI from image")) {
			rois = new Roi[1];
			rois[0] = imageRoi;
		}
		else if (region.equals("ROIs from manager")) {
			rois = roiManager.getRoisAsArray();
		}
		else {
			rois = new Roi[1];
			rois[0] = new Roi(new Rectangle(0, 0, (int) dataset.dimension(0),
				(int) dataset.dimension(1)));
		}

		if (image != null) {
			image.deleteRoi();
			image.setOverlay(null);
		}

		// Build log
		LogBuilder builder = new LogBuilder();
		String log = LogBuilder.buildTitleBlock("DNA Finder");
		addInputParameterLog(builder);
		log += builder.buildParameterList();
		logService.info(log);

		// Used to store dna list for multi-frame search
		dnaStack = new ConcurrentHashMap<>();

		double startTime = System.currentTimeMillis();
		logService.info("Finding DNAs...");
		if (allFrames) {

			int zDim = dataset.getImgPlus().dimensionIndex(Axes.Z);
			int zSize = (int) dataset.getImgPlus().dimension(zDim);

			int tDim = dataset.getImgPlus().dimensionIndex(Axes.TIME);
			int tSize = (int) dataset.getImgPlus().dimension(tDim);

			final int frameCount = (swapZandT) ? zSize : tSize;

			List<Runnable> tasks = new ArrayList<>();
			for (int t = 0; t < frameCount; t++) {
				final int theT = t;
				tasks.add(() -> dnaStack.put(theT, findDNAsInT(Integer.parseInt(channel),
					theT, rois, 1)));
			}

			MarsUtil.threadPoolBuilder(statusService, logService, () -> statusService
				.showStatus(dnaStack.size(), frameCount, "Finding DNAs for " + dataset
					.getName()), tasks, nThreads);

		}
		else dnaStack.put(theT, findDNAsInT(Integer.parseInt(channel), theT, rois, nThreads));

		logService.info("Time: " + DoubleRounder.round((System.currentTimeMillis() -
			startTime) / 60000, 2) + " minutes.");

		if (generateDNACountTable) generateDNACountTable();

		if (generateDNATable) generateDNATable();

		if (addToRoiManger) addToRoiManager();

		if (image != null && imageRoi != null) image.setRoi(imageRoi);

		logService.info("Finished in " + DoubleRounder.round((System
			.currentTimeMillis() - startTime) / 60000, 2) + " minutes.");
		logService.info(LogBuilder.endBlock(true));
	}

	@SuppressWarnings("unchecked")
	private <T extends RealType<T> & NativeType<T>> List<DNASegment> findDNAsInT(
		int channel, int t, Roi[] processingRois, int numThreads)
	{

		RandomAccessibleInterval<T> img = (swapZandT) ? MarsImageUtils
			.get2DHyperSlice((ImgPlus<T>) dataset.getImgPlus(), t, -1, -1)
			: MarsImageUtils.get2DHyperSlice((ImgPlus<T>) dataset.getImgPlus(), 0,
				channel, t);

		DNAFinder<T> dnaFinder = new DNAFinder<>(opService);
		dnaFinder.setGaussianSigma(gaussSigma);
		dnaFinder.setOptimalDNALength(optimalDNALength);
		dnaFinder.setAngle(angle);
		dnaFinder.setMinimumDistance(minimumDistance);
		dnaFinder.setYDNAEndSearchRadius(yDNAEndSearchRadius);
		dnaFinder.setDogFilterRadius(dogFilterRadius);
		dnaFinder.setFitRadius(fitRadius);
		if (isEarlierVersion()) {
			dnaFinder.setThreshold(threshold);
			dnaFinder.setUseDogFiler(useDogFilter);
			dnaFinder.setXDNAEndSearchRadius(xDNAEndSearchRadius);
			dnaFinder.setFilterByMedianIntensity(medianIntensityFilter);
			dnaFinder.setMedianIntensityLowerBound(medianIntensityLowerBound);
			dnaFinder.setFilterByVariance(varianceFilter);
			dnaFinder.setVarianceUpperBound(varianceUpperBound);
			dnaFinder.setFit(fit);
			dnaFinder.setFitSecondOrder(fitSecondOrder);
		}
		else {
			dnaFinder.setThresholdInNoiseUnits(true);
			dnaFinder.setThreshold(noiseThreshold);
			dnaFinder.setXDNAEndSearchRadius(maximumTilt);
			dnaFinder.setMinimumContinuity(minimumContinuity);
			dnaFinder.setFit(true);
		}

		List<IterableRegion<BoolType>> regionList =
				new ArrayList<>();
		for (Roi roi : processingRois) {
			// Convert from Roi to IterableInterval
			RealMask roiMask = convertService.convert(roi,
					RealMask.class);
			IterableRegion<BoolType> iterableROI = MarsImageUtils.toIterableRegion(
					roiMask, img);
			regionList.add(iterableROI);
		}

		return dnaFinder.findDNAs(img, regionList, t, numThreads);
	}

	/** True if a macro or script uses the settings of earlier versions. */
	private boolean isEarlierVersion() {
		return threshold > 0;
	}

	private void generateDNACountTable() {
		logService.info("Generating DNA count table..");
		dnaCount = new MarsTable("DNA_Count_" + image.getTitle());
		DoubleColumn frameColumn = new DoubleColumn("T");
		DoubleColumn countColumn = new DoubleColumn("DNAs");

		for (int t : dnaStack.keySet()) {
			frameColumn.addValue(t);
			countColumn.addValue(dnaStack.get(t).size());
		}
		dnaCount.add(frameColumn);
		dnaCount.add(countColumn);
		dnaCount.sort("T");

		// Make sure the output table has the correct name
		getInfo().getMutableOutput("dnaCount", MarsTable.class).setLabel(dnaCount
			.getName());
	}

	private void generateDNATable() {
		logService.info("Generating peak table..");
		// build a table with all peaks
		String title = "DNAs Table - " + dataset.getName();
		dnaTable = new MarsTable(title, "T", DNASegment.X1, DNASegment.Y1, DNASegment.X2, DNASegment.Y2, DNASegment.LENGTH,
				DNASegment.MEDIAN_INTENSITY, DNASegment.INTENSITY_VARIANCE,
				DNASegment.CONTINUITY);

		int row = 0;
		for (int t : dnaStack.keySet()) {
			List<DNASegment> tDNAs = dnaStack.get(t);
			for (DNASegment tDNA : tDNAs) {
				dnaTable.appendRow();
				dnaTable.setValue("T", row, t);
				dnaTable.setValue(DNASegment.X1, row, tDNA.getX1());
				dnaTable.setValue(DNASegment.Y1, row, tDNA.getY1());
				dnaTable.setValue(DNASegment.X2, row, tDNA.getX2());
				dnaTable.setValue(DNASegment.Y2, row, tDNA.getY2());
				dnaTable.setValue(DNASegment.LENGTH, row, tDNA.getLength());
				dnaTable.setValue(DNASegment.MEDIAN_INTENSITY, row, tDNA
						.getMedianIntensity());
				dnaTable.setValue(DNASegment.INTENSITY_VARIANCE, row, tDNA
						.getVariance());
				dnaTable.setValue(DNASegment.CONTINUITY, row, tDNA.getContinuity());
				row++;
			}
		}

		dnaTable.sort("T");

		// Make sure the output table has the correct name
		getInfo().getMutableOutput("dnaTable", MarsTable.class).setLabel(dnaTable
			.getName());
	}

	private void addToRoiManager() {
		logService.info(
			"Adding Peaks to the RoiManager. This might take a while...");
		int dnaNumber = 1;
		for (int t : dnaStack.keySet()) {
			dnaNumber = AddToManager(dnaStack.get(t), Integer.parseInt(channel), t,
				dnaNumber);
		}
		statusService.showStatus("Done adding ROIs to Manager");
	}

	private int AddToManager(List<DNASegment> segments, int channel, int t,
		int startingPeakNum)
	{
		if (roiManager == null) roiManager = new RoiManager();
		int dnaCount = startingPeakNum;
		if (!segments.isEmpty()) {
			for (DNASegment segment : segments) {
				Line line = new Line(segment.getX1(), segment.getY1(), segment.getX2(),
					segment.getY2());
				// if (moleculeNames) line.setName("Molecule" + dnaCount);
				// else

				line.setName(MarsMath.getUUID58());

				if (swapZandT) line.setPosition(channel, t + 1, 1);
				else line.setPosition(channel, 1, t + 1);

				roiManager.addRoi(line);
				dnaCount++;
			}
		}
		return dnaCount;
	}

	@Override
	public void preview() {
		if (preview) {
			if (swapZandT) image.setSlice(theT + 1);
			else image.setPosition(Integer.parseInt(channel) + 1, 1, theT + 1);

			ExecutorService es = Executors.newSingleThreadExecutor();
			try {
				es.submit(() -> {
					if (imageRoi == null && image.getRoi() != null) imageRoi = image
						.getRoi();

					if (region.equals("ROI from image")) {
						rois = new Roi[1];
						rois[0] = imageRoi;
					}
					else if (region.equals("ROIs from manager")) {
						rois = roiManager.getRoisAsArray();
					}
					else {
						rois = new Roi[1];
						rois[0] = new Roi(new Rectangle(0, 0, (int) dataset.dimension(0),
							(int) dataset.dimension(1)));
					}

					List<DNASegment> segments = findDNAsInT(Integer.parseInt(channel),
						theT, rois, Runtime.getRuntime().availableProcessors());

					if (Thread.currentThread().isInterrupted()) return;

					Overlay overlay = new Overlay();
					if (segments.size() > 0) {
						for (DNASegment segment : segments) {
							Line line = new Line(segment.getX1(), segment.getY1(), segment
								.getX2(), segment.getY2());

							line.setName(getPreviewLabel(segment));

							overlay.add(line);
							if (Thread.currentThread().isInterrupted()) return;
						}
						overlay.drawLabels(true);
						overlay.drawNames(true);
						overlay.setLabelColor(new Color(255, 255, 255));
					}

					final String countString = "count: " + segments.size();
					final MutableModuleItem<String> preFrameCount = getInfo()
						.getMutableInput("tDNACount", String.class);
					preFrameCount.setValue(this, countString);

					SwingUtilities.invokeLater(() -> {
						if (image != null) {
							image.deleteRoi();
							image.setOverlay(overlay);

							for (Window window : Window.getWindows())
								if (window instanceof JDialog && ((JDialog) window).getTitle()
									.equals(getInfo().getLabel())) MarsUtil
										.updateJLabelTextInContainer(window, "count: ",
											countString);
						}
					});
				}).get(previewTimeout, TimeUnit.SECONDS);
			}
			catch (TimeoutException e1) {
				es.shutdownNow();
				uiService.showDialog(
					"Preview took too long. Try a smaller region, a higher threshold, or try again with a longer delay before preview timeout.",
					MessageType.ERROR_MESSAGE, OptionType.DEFAULT_OPTION);
				cancel();
			}
			catch (InterruptedException | ExecutionException e2) {
				es.shutdownNow();
				cancel();
			}
			es.shutdownNow();
		}
	}

	private String getPreviewLabel(final DNASegment segment) {
		if (previewLabelType.equals("Continuity")) return String.valueOf(
			DoubleRounder.round(segment.getContinuity(), 2));
		final double value = previewLabelType.equals("Variance intensity") ? segment
			.getVariance() : segment.getMedianIntensity();
		if (value > 1_000_000) return DoubleRounder.round(value / 1_000_000, 2) +
			" m";
		if (value > 1000) return DoubleRounder.round(value / 1000, 2) + " k";
		return (int) value + "";
	}

	/** Called when the button below the angle is pressed. */
	@SuppressWarnings("unused")
	protected void useLineSelection() {
		// The preview removes it from the image.
		final Roi roi = image == null ? null : image.getRoi() != null ? image
			.getRoi() : imageRoi;
		if (!(roi instanceof Line) || ((Line) roi).getRawLength() < 1) {
			uiService.showDialog(
				"There is no line selection. Draw a line from the start to the end of a typical DNA with the straight line tool first.",
				MessageType.ERROR_MESSAGE, OptionType.DEFAULT_OPTION);
			return;
		}
		final Line line = (Line) roi;
		final DNASegment segment = new DNASegment(line.x1d, line.y1d, line.x2d,
			line.y2d);
		optimalDNALength = (int) Math.round(segment.getLength());
		angle = Math.round(segment.getAngle() * 10) / 10.0;
	}

	/** Called when the openWebPage button is pressed. */
	@SuppressWarnings("unused")
	protected void openWebPage() {
		try {
			String urlString =
				"https://duderstadt-lab.github.io/mars-docs/docs/image/DNA_finder/";
			URL url = new URL(urlString);
			platformService.open(url);
		}
		catch (Exception e) {
			// do nothing
		}
	}

	@Override
	public void cancel() {
		if (image != null) {
			image.setOverlay(null);
			if (imageRoi != null) image.setRoi(imageRoi);
		}
	}

	/** Called when the {@link #preview} parameter value changes. */
	@SuppressWarnings("unused")
	protected void previewChanged() {
		// When preview box is unchecked, reset the Roi back to how it was before.
		if (!preview) cancel();
	}

	private void addInputParameterLog(LogBuilder builder) {
		if (image != null) {
			builder.addParameter("Image title", image.getTitle());
			if (image.getOriginalFileInfo() != null && image
				.getOriginalFileInfo().directory != null)
			{
				builder.addParameter("Image directory", image
					.getOriginalFileInfo().directory);
			}
		}
		else {
			builder.addParameter("Dataset name", dataset.getName());
		}
		builder.addParameter("Region", region);
		if (region.equals("ROI from image") && imageRoi != null) builder
			.addParameter("ROI from image", imageRoi.toString());
		builder.addParameter("Channel", channel);
		builder.addParameter("Gaussian smoothing sigma", String.valueOf(
			this.gaussSigma));
		builder.addParameter("DoG radius", String.valueOf(dogFilterRadius));
		builder.addParameter("Minimum distance", String.valueOf(minimumDistance));
		builder.addParameter("Optimal DNA length", String.valueOf(
			optimalDNALength));
		builder.addParameter("Angle", String.valueOf(angle));
		builder.addParameter("DNA end search radius Y", String.valueOf(
			yDNAEndSearchRadius));
		builder.addParameter("Fit radius", String.valueOf(fitRadius));
		if (isEarlierVersion()) {
			builder.addParameter("DoG filter", String.valueOf(useDogFilter));
			builder.addParameter("Threshold", String.valueOf(threshold));
			builder.addParameter("DNA end search radius X", String.valueOf(
				xDNAEndSearchRadius));
			builder.addParameter("Filter by median intensity", String.valueOf(
				medianIntensityFilter));
			builder.addParameter("Median intensity lower bound", String.valueOf(
				medianIntensityLowerBound));
			builder.addParameter("Filter by variance", String.valueOf(
				varianceFilter));
			builder.addParameter("Intensity variance upper bound", String.valueOf(
				varianceUpperBound));
			builder.addParameter("Fit peaks", String.valueOf(fit));
			builder.addParameter("Fit 2nd order", String.valueOf(fitSecondOrder));
		}
		else {
			builder.addParameter("Threshold (x noise)", String.valueOf(
				noiseThreshold));
			builder.addParameter("Minimum continuity", String.valueOf(
				minimumContinuity));
			builder.addParameter("Maximum tilt", String.valueOf(maximumTilt));
		}
		builder.addParameter("Generate peak table", String.valueOf(
			generateDNATable));
		builder.addParameter("Add to ROI Manager", String.valueOf(addToRoiManger));
		builder.addParameter("Process all frames", String.valueOf(allFrames));
		builder.addParameter("Thread count", nThreads);
	}

	public MarsTable getDNACountTable() {
		return dnaCount;
	}

	public MarsTable getDNATable() {
		return dnaTable;
	}

	public void setDataset(Dataset dataset) {
		this.dataset = dataset;
	}

	public Dataset getDataset() {
		return dataset;
	}

	public void setRegion(String region) {
		this.region = region;
	}

	public String getRegion() {
		return region;
	}

	public void setROIs(Roi[] rois) {
		this.rois = rois;
		this.region = "ROIs from manager";
	}

	public Roi[] getROIs() {
		return rois;
	}

	public void setChannel(int channel) {
		this.channel = String.valueOf(channel);
	}

	public int getChannel() {
		return Integer.parseInt(channel);
	}

	public void setT(int theT) {
		this.theT = theT;
	}

	public int getT() {
		return theT;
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

	/** Threshold for the ends as a multiple of the noise in the image. */
	public void setNoiseThreshold(double noiseThreshold) {
		this.noiseThreshold = noiseThreshold;
	}

	public double getNoiseThreshold() {
		return noiseThreshold;
	}

	/** From 0 to 1. Not used if {@link #setThreshold(double)} is set. */
	public void setMinimumContinuity(double minimumContinuity) {
		this.minimumContinuity = minimumContinuity;
	}

	public double getMinimumContinuity() {
		return minimumContinuity;
	}

	/** Not used if {@link #setThreshold(double)} is set. */
	public void setMaximumTilt(int maximumTilt) {
		this.maximumTilt = maximumTilt;
	}

	public int getMaximumTilt() {
		return maximumTilt;
	}

	/**
	 * Threshold for the ends in pixel values. If this is set, DNAs are found as in
	 * earlier versions: linked by distance, with the filters for the intensity and
	 * without a minimum continuity.
	 */
	public void setThreshold(double threshold) {
		this.threshold = threshold;
	}

	public double getThreshold() {
		return threshold;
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
	public void setAngle(double angle) {
		this.angle = angle;
	}

	public double getAngle() {
		return angle;
	}

	public void setYDNAEndSearchRadius(int yDNAEndSearchRadius) {
		this.yDNAEndSearchRadius = yDNAEndSearchRadius;
	}

	public int getYDNAEndSearchRadius() {
		return yDNAEndSearchRadius;
	}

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

	public double getVarianceUpperBound() {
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

	public void setGenerateDNACountTable(boolean generateDNACountTable) {
		this.generateDNACountTable = generateDNACountTable;
	}

	public boolean getGenerateDNACountTable() {
		return generateDNACountTable;
	}

	public void setGenerateDNATable(boolean generatePeakTable) {
		this.generateDNATable = generatePeakTable;
	}

	public boolean getGenerateDNATable() {
		return generateDNATable;
	}

	public void setAddToRoiManager(boolean addToRoiManger) {
		this.addToRoiManger = addToRoiManger;
	}

	public boolean getAddToRoiManager() {
		return addToRoiManger;
	}

	public void setProcessAllFrames(boolean allFrames) {
		this.allFrames = allFrames;
	}

	public boolean getProcessAllFrames() {
		return allFrames;
	}

	public void setFit(boolean fit) {
		this.fit = fit;
	}

	public boolean getFit() {
		return fit;
	}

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

	public void setThreads(int nThreads) {
		this.nThreads = nThreads;
	}

	public int getThreads() {
		return this.nThreads;
	}
}
