package org.clas.modules.analysis;
import org.jlab.io.hipo.HipoDataSource;
import org.jlab.io.base.DataEvent;
import org.jlab.io.base.DataBank;
import org.jlab.groot.data.H1F;
import org.jlab.geom.detector.alert.AHDC.AlertDCFactory;
import org.jlab.geom.detector.alert.AHDC.AlertDCDetector;
import org.jlab.geom.prim.Line3D;
import org.jlab.geom.prim.Point3D;
import org.jlab.geom.prim.Vector3D;
import org.jlab.geom.base.ConstantProvider;
import org.jlab.detector.calib.utils.DatabaseConstantProvider;
import org.jlab.groot.math.F1D;
import javax.swing.*;
import java.io.OutputStream;
import java.io.PrintStream;
import java.util.*;
public class AHDC_T0_Calibration_Tool2 {
    private static Map<String, double[]> wireGeomCache = new HashMap<>();
    private static final int MIN_HITS = 7;
    private static final int MIN_SUPERLAYERS = 4;
    static int sectorId = 1;
    // === Detector & IO ===
    static AlertDCDetector detector;
    private JTextField inputFileField;
    private JTextField outputDirectoryField;
    private JTextArea logArea;
    private JLabel statusLabel;
    private JProgressBar progressBar;
    private JButton runCalibrationButton;
    private final Map<String, H1F> clustMap = new LinkedHashMap<>();
    private static final int WIRE_HIST_BINS = 200;
    private static final double WIRE_HIST_MIN = 0.0;
    private static final double WIRE_HIST_MAX = 800.0;

    public AHDC_T0_Calibration_Tool2() {
        // Load detector geometry and build the fixed wire-geometry cache.
        ConstantProvider cp = new DatabaseConstantProvider(1, "default", "default");
        AlertDCFactory factory = new AlertDCFactory();
        detector = factory.createDetectorCLAS(cp);
        precomputeWireGeometry();
        buildCalibrationGUI();
    }
    private void buildCalibrationGUI() {
        JFrame frame = new JFrame("AHDC T0 Calibration Tool");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel root = new JPanel(new java.awt.BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel filePanel = new JPanel();
        filePanel.setLayout(new BoxLayout(filePanel, BoxLayout.Y_AXIS));

        inputFileField = new JTextField(42);
        JButton browseInputButton = new JButton("Browse...");
        browseInputButton.addActionListener(e -> chooseHipoFile(frame));
        JPanel inputRow = new JPanel(new java.awt.BorderLayout(8, 0));
        inputRow.add(new JLabel("Input HIPO file:"), java.awt.BorderLayout.WEST);
        inputRow.add(inputFileField, java.awt.BorderLayout.CENTER);
        inputRow.add(browseInputButton, java.awt.BorderLayout.EAST);

        outputDirectoryField = new JTextField(
                new java.io.File(System.getProperty("user.home"), "AHDC_T0_CCDB").getAbsolutePath(), 42);
        JButton browseOutputButton = new JButton("Browse...");
        browseOutputButton.addActionListener(e -> chooseOutputDirectory(frame));
        JPanel outputRow = new JPanel(new java.awt.BorderLayout(8, 0));
        outputRow.add(new JLabel("Output folder:"), java.awt.BorderLayout.WEST);
        outputRow.add(outputDirectoryField, java.awt.BorderLayout.CENTER);
        outputRow.add(browseOutputButton, java.awt.BorderLayout.EAST);

        filePanel.add(inputRow);
        filePanel.add(Box.createVerticalStrut(8));
        filePanel.add(outputRow);
        filePanel.add(Box.createVerticalStrut(8));

        JLabel methodInfo = new JLabel("Creates both tables: (Peak − 50 ns) and [(75% of peak height from y=0) − 35 ns].");
        filePanel.add(methodInfo);
        root.add(filePanel, java.awt.BorderLayout.NORTH);

        logArea = new JTextArea(22, 80);
        logArea.setEditable(false);
        logArea.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
        root.add(new JScrollPane(logArea), java.awt.BorderLayout.CENTER);

        JPanel bottom = new JPanel(new java.awt.BorderLayout(8, 5));
        JPanel statusPanel = new JPanel(new java.awt.BorderLayout(8, 0));
        statusLabel = new JLabel("Select a HIPO file and output folder.");
        progressBar = new JProgressBar();
        progressBar.setStringPainted(true);
        progressBar.setString("Ready");
        statusPanel.add(statusLabel, java.awt.BorderLayout.CENTER);
        statusPanel.add(progressBar, java.awt.BorderLayout.SOUTH);

        runCalibrationButton = new JButton("Run Calibration and Export CCDB Tables");
        runCalibrationButton.addActionListener(e -> startCalibration());

        bottom.add(statusPanel, java.awt.BorderLayout.CENTER);
        bottom.add(runCalibrationButton, java.awt.BorderLayout.SOUTH);
        root.add(bottom, java.awt.BorderLayout.SOUTH);

        frame.setContentPane(root);
        frame.pack();
        frame.setMinimumSize(new java.awt.Dimension(850, 560));
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        redirectConsoleToLog();
        System.out.println("AHDC T0 Calibration Tool ready.");
        System.out.println("Select one HIPO file, choose an output folder, and run the calibration.");
        System.out.println("All detector wires are initialized; only wires passing the T0 quality checks are exported.");
    }
    private void chooseHipoFile(JFrame parent) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select AHDC HIPO file");
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                "HIPO files (*.hipo)", "hipo"));
        if (chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION) {
            inputFileField.setText(chooser.getSelectedFile().getAbsolutePath());
            if (outputDirectoryField.getText().trim().isEmpty()) {
                outputDirectoryField.setText(chooser.getSelectedFile().getParent());
            }
        }
    }
    private void chooseOutputDirectory(JFrame parent) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select output folder for CCDB tables");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        if (chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION) {
            outputDirectoryField.setText(chooser.getSelectedFile().getAbsolutePath());
        }
    }
    private void redirectConsoleToLog() {
        OutputStream guiOutput = new OutputStream() {
            private final StringBuilder line = new StringBuilder();

            @Override
            public void write(int value) {
                if (value == '\n') {
                    final String message;
                    synchronized (line) {
                        message = line.toString();
                        line.setLength(0);
                    }
                    SwingUtilities.invokeLater(() -> {
                        logArea.append(message + "\n");
                        logArea.setCaretPosition(logArea.getDocument().getLength());
                    });
                } else if (value != '\r') {
                    synchronized (line) {
                        line.append((char) value);
                    }
                }
            }
        };
        System.setOut(new PrintStream(guiOutput, true));
        System.setErr(new PrintStream(guiOutput, true));
    }

    private void startCalibration() {
        String inputPath = inputFileField.getText().trim();
        String outputPath = outputDirectoryField.getText().trim();

        if (inputPath.isEmpty()) {
            JOptionPane.showMessageDialog(null, "Please select an input HIPO file.",
                    "Missing input", JOptionPane.WARNING_MESSAGE);
            return;
        }
        java.io.File inputFile = new java.io.File(inputPath);
        if (!inputFile.isFile() || !inputFile.canRead()) {
            JOptionPane.showMessageDialog(null, "The selected HIPO file does not exist or cannot be read.",
                    "Invalid input", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (outputPath.isEmpty()) {
            JOptionPane.showMessageDialog(null, "Please select an output folder.",
                    "Missing output folder", JOptionPane.WARNING_MESSAGE);
            return;
        }
        java.io.File outputDirectory = new java.io.File(outputPath);
        if ((!outputDirectory.exists() && !outputDirectory.mkdirs()) || !outputDirectory.isDirectory()) {
            JOptionPane.showMessageDialog(null, "Cannot create or access the selected output folder.",
                    "Invalid output folder", JOptionPane.ERROR_MESSAGE);
            return;
        }

        String selectedBaseName = inputFile.getName();
        int selectedDot = selectedBaseName.lastIndexOf('.');
        if (selectedDot > 0) selectedBaseName = selectedBaseName.substring(0, selectedDot);
        java.io.File oldPeakTable = new java.io.File(outputDirectory,
                selectedBaseName + "_T0_peakMinus50.txt");
        java.io.File old75Table = new java.io.File(outputDirectory,
                selectedBaseName + "_T0_75percentMinus35.txt");
        if ((oldPeakTable.exists() || old75Table.exists())
                && JOptionPane.showConfirmDialog(null,
                "One or both output tables already exist. Overwrite them?",
                "Confirm overwrite", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }

        runCalibrationButton.setEnabled(false);
        progressBar.setIndeterminate(true);
        progressBar.setString("Processing HIPO file...");
        statusLabel.setText("Calibration is running. Large files may take several hours.");
        logArea.setText("");

        SwingWorker<Void, Void> worker = new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {

                System.out.println("==================================================");
                System.out.println("AHDC T0 CALIBRATION");
                System.out.println("Input:  " + inputFile.getAbsolutePath());
                System.out.println("Output: " + outputDirectory.getAbsolutePath());
                System.out.println("Sector: " + sectorId);
                System.out.println("==================================================");

                clearWireHistograms();
                initializeAllWireHistograms();
                processFileAndFillHistograms(inputFile.getAbsolutePath());

                String baseName = inputFile.getName();
                int dot = baseName.lastIndexOf('.');
                if (dot > 0) baseName = baseName.substring(0, dot);

                writeT0Tables(outputDirectory, baseName);
                return null;
            }

            @Override
            protected void done() {
                progressBar.setIndeterminate(false);
                progressBar.setString("Finished");
                runCalibrationButton.setEnabled(true);
                try {
                    get();
                    statusLabel.setText("Calibration finished. Both CCDB tables were exported.");
                    System.out.println("Calibration completed successfully.");
                } catch (Exception ex) {
                    statusLabel.setText("Calibration failed. See the log for details.");
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    cause.printStackTrace();
                    JOptionPane.showMessageDialog(null, cause.getMessage(),
                            "Calibration failed", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    private void initializeAllWireHistograms() {
        List<String> keys = new ArrayList<>(wireGeomCache.keySet());
        Collections.sort(keys, (a, b) -> {
            String[] aa = a.split("_");
            String[] bb = b.split("_");
            int layerCompare = Integer.compare(Integer.parseInt(aa[0]), Integer.parseInt(bb[0]));
            return layerCompare != 0 ? layerCompare
                    : Integer.compare(Integer.parseInt(aa[1]), Integer.parseInt(bb[1]));
        });
        for (String key : keys) createWireHistogramsIfNeeded(key);
        System.out.println("Initialized timing histograms for " + keys.size() + " detector wires.");
    }

    private void writeT0Tables(java.io.File outputDirectory, String baseName) throws Exception {
        java.io.File peakFile = new java.io.File(outputDirectory,
                baseName + "_T0_peakMinus50.txt");
        java.io.File percentFile = new java.io.File(outputDirectory,
                baseName + "_T0_75percentMinus35.txt");

        int acceptedPeak = 0;
        int accepted75 = 0;
        int rejected = 0;
        int totalWires = 0;

        List<String> keys = new ArrayList<>(clustMap.keySet());
        Collections.sort(keys, (a, b) -> {
            String[] aa = a.split("_");
            String[] bb = b.split("_");
            int layerCompare = Integer.compare(Integer.parseInt(aa[0]), Integer.parseInt(bb[0]));
            return layerCompare != 0 ? layerCompare
                    : Integer.compare(Integer.parseInt(aa[1]), Integer.parseInt(bb[1]));
        });

        try (java.io.PrintWriter peakOut = new java.io.PrintWriter(
                     new java.io.BufferedWriter(new java.io.FileWriter(peakFile)));
             java.io.PrintWriter percentOut = new java.io.PrintWriter(
                     new java.io.BufferedWriter(new java.io.FileWriter(percentFile)))) {

            String header = "#& sector layer component t0 dt0 extra1 extra2 chi2ndf";
            peakOut.println(header);
            percentOut.println(header);

            for (String key : keys) {
                totalWires++;
                H1F hist = clustMap.get(key);
                if (hist == null) {
                    rejected++;
                    continue;
                }

                double entries = 0.0;
                for (int bin = 0; bin < hist.getAxis().getNBins(); bin++) {
                    entries += hist.getBinContent(bin);
                }
                if (entries < 0) {
                    rejected++;
                    System.out.printf("REJECTED %s: only %.0f clustered entries (minimum 0).%n", key, entries);
                    continue;
                }

                GaussianFitResult peakResult = fitHistogramGaussian(hist, "CCDB_" + key);
                if (peakResult == null || !peakResult.accepted
                        || !Double.isFinite(peakResult.histogramPeak)
                        || !Double.isFinite(peakResult.sigma)
                        || peakResult.histogramPeak < 150.0
                        || peakResult.histogramPeak > 500.0
                        || peakResult.sigma < 3.0
                        || peakResult.sigma > 100.0
                        || peakResult.function == null
                        || peakResult.function.getParameter(1) <= 0.0) {
                    rejected++;
                    System.out.println("REJECTED " + key + ": peak quality requirements not met.");
                    continue;
                }

                String[] parts = key.split("_");
                int layer = Integer.parseInt(parts[0]);
                int wire = Integer.parseInt(parts[1]);

                double peakT0 = peakResult.histogramPeak - 60.0;
                peakOut.printf(Locale.US, "%d %d %d %.6f %.6f %.6f %.6f %.6f%n",
                        sectorId, layer, wire, peakT0, 0.0, 0.0, 0.0, 0.0);
                acceptedPeak++;

                double x75 = find75PercentCrossingFromZero(hist);
                if (Double.isFinite(x75)) {
                    double t075 = x75 - 40.0;
                    percentOut.printf(Locale.US, "%d %d %d %.6f %.6f %.6f %.6f %.6f%n",
                            sectorId, layer, wire, t075, 0.0, 0.0, 0.0, 0.0);
                    accepted75++;
                    System.out.printf(Locale.US,
                            "WIRE %s | peak=%.3f ns | T0(peak-50)=%.3f ns | x75=%.3f ns | T0(75%%-35)=%.3f ns%n",
                            key, peakResult.histogramPeak, peakT0, x75, t075);
                } else {
                    System.out.println("WIRE " + key + ": peak method accepted; 75% rising-edge crossing not found.");
                }
            }
        }

        System.out.println();
        System.out.println("================ CCDB EXPORT SUMMARY ================");
        System.out.println("Detector wires considered: " + totalWires);
        System.out.println("Peak - 50 ns rows written: " + acceptedPeak);
        System.out.println("75% height - 35 ns rows written: " + accepted75);
        System.out.println("Wires rejected by peak/statistics checks: " + rejected);
        System.out.println("Peak table: " + peakFile.getAbsolutePath());
        System.out.println("75% table:  " + percentFile.getAbsolutePath());
        System.out.println("=====================================================");
    }

    // Finds the rising-edge crossing at 75% of the absolute smoothed peak height.
    private double find75PercentCrossingFromZero(H1F hist) {
        if (hist == null) return Double.NaN;

        final double searchMin = 150.0;
        final double searchMax = 500.0;
        int nBins = hist.getAxis().getNBins();
        int firstBin = Math.max(0, hist.getAxis().getBin(searchMin));
        int lastBin = Math.min(nBins - 1, hist.getAxis().getBin(searchMax));
        if (lastBin <= firstBin + 2) return Double.NaN;

        double[] smooth = new double[nBins];
        for (int bin = firstBin; bin <= lastBin; bin++) {
            double sum = 0.0;
            int count = 0;
            for (int offset = -1; offset <= 1; offset++) {
                int neighbor = bin + offset;
                if (neighbor < firstBin || neighbor > lastBin) continue;
                sum += hist.getBinContent(neighbor);
                count++;
            }
            smooth[bin] = count > 0 ? sum / count : 0.0;
        }

        int maxBin = firstBin;
        double peakHeight = -1.0;
        for (int bin = firstBin; bin <= lastBin; bin++) {
            if (smooth[bin] > peakHeight) {
                peakHeight = smooth[bin];
                maxBin = bin;
            }
        }
        if (peakHeight <= 0.0) return Double.NaN;

        double y75 = 0.75 * peakHeight;
        int lowerBin = maxBin;
        while (lowerBin > firstBin && smooth[lowerBin] > y75) lowerBin--;
        if (lowerBin >= maxBin || smooth[lowerBin] > y75) return Double.NaN;

        int upperBin = lowerBin + 1;
        double yLow = smooth[lowerBin];
        double yHigh = smooth[upperBin];
        if (yHigh <= yLow || yHigh < y75) return Double.NaN;

        double xLow = hist.getAxis().getBinCenter(lowerBin);
        double xHigh = hist.getAxis().getBinCenter(upperBin);
        return xLow + (y75 - yLow) * (xHigh - xLow) / (yHigh - yLow);
    }
    private void precomputeWireGeometry() {

        wireGeomCache.clear();

        for (int sl = 1; sl <= detector.getSector(sectorId).getNumSuperlayers(); sl++) {

            int nLayers = detector.getSector(sectorId).getSuperlayer(sl).getNumLayers();

            for (int layer = 1; layer <= nLayers; layer++) {

                int nWires = detector.getSector(sectorId).getSuperlayer(sl).getLayer(layer).getNumComponents();

                for (int wireId = 1; wireId <= nWires; wireId++) {

                    Line3D wireLine = detector.getSector(sectorId)
                            .getSuperlayer(sl)
                            .getLayer(layer)
                            .getComponent(wireId)
                            .getLine();

                    Point3D p1 = wireLine.origin();
                    Point3D p2 = wireLine.end();

                    int layerCode = sl * 10 + layer;
                    String key = layerCode + "_" + wireId;

                    wireGeomCache.put(key, new double[]{
                            p1.x(), p1.y(), p1.z(),
                            p2.x(), p2.y(), p2.z(),
                            p2.z() - p1.z()
                    });
                }
            }
        }

        System.out.println("Precomputed wire geometry for " + wireGeomCache.size() + " wires.");
    }

    private void clearWireHistograms() {
        clustMap.clear();
    }

    private static class GaussianFitResult {
        F1D function;
        double histogramPeak;
        double mean;
        double sigma;
        boolean accepted;

        GaussianFitResult(F1D function, double histogramPeak,
                          double mean, double sigma, boolean accepted) {
            this.function = function;
            this.histogramPeak = histogramPeak;
            this.mean = mean;
            this.sigma = sigma;
            this.accepted = accepted;
        }
    }
    private GaussianFitResult fitHistogramGaussian(H1F hist, String name) {

        final double SEARCH_MIN = 150.0;
        final double SEARCH_MAX = 500.0;

        if (hist == null) return null;

        int nBins = hist.getAxis().getNBins();

        int firstBin = Math.max(0, hist.getAxis().getBin(SEARCH_MIN));
        int lastBin = Math.min(nBins - 1, hist.getAxis().getBin(SEARCH_MAX));

        if (lastBin <= firstBin + 4) return null;

        // 1. Count entries in the search region

        double totalCounts = 0.0;

        for (int b = firstBin; b <= lastBin; b++) {
            totalCounts += hist.getBinContent(b);
        }

        if (totalCounts < 0.0) {
            System.out.printf(
                    "[PEAK] %s rejected: only %.0f entries%n",
                    name, totalCounts
            );
            return null;
        }

        // 2. Smooth histogram using a 3-bin moving average

        double[] smooth = new double[nBins];

        for (int b = firstBin; b <= lastBin; b++) {

            double sum = 0.0;
            int count = 0;

            for (int j = -1; j <= 1; j++) {

                int bin = b + j;

                if (bin < firstBin || bin > lastBin) continue;

                sum += hist.getBinContent(bin);
                count++;
            }

            smooth[b] = count > 0 ? sum / count : 0.0;
        }

        // 3. Find maximum of smoothed distribution

        int maxBin = firstBin;
        double maxContent = -1.0;

        for (int b = firstBin; b <= lastBin; b++) {

            if (smooth[b] > maxContent) {
                maxContent = smooth[b];
                maxBin = b;
            }
        }

        if (maxContent <= 0.0) return null;

        // 4. Estimate background from both ends of range

        List<Double> edgeValues = new ArrayList<>();

        int edgeBins = Math.max(3, (lastBin - firstBin + 1) / 10);

        for (int b = firstBin; b < firstBin + edgeBins; b++) {
            edgeValues.add(smooth[b]);
        }

        for (int b = lastBin - edgeBins + 1; b <= lastBin; b++) {
            edgeValues.add(smooth[b]);
        }

        Collections.sort(edgeValues);

        double background = edgeValues.get(edgeValues.size() / 2);

        double peakHeight = maxContent - background;

        if (peakHeight <= 0.0) return null;

        // 5. Parabolic interpolation around maximum

        double binWidth =
                hist.getAxis().getBinWidth(maxBin);

        double delta = 0.0;

        if (maxBin > firstBin && maxBin < lastBin) {

            double yLeft = smooth[maxBin - 1];
            double yCenter = smooth[maxBin];
            double yRight = smooth[maxBin + 1];

            double denominator =
                    yLeft - 2.0 * yCenter + yRight;

            if (Math.abs(denominator) > 1.0e-10) {

                delta = 0.5 * (yLeft - yRight) / denominator;

                // Keep interpolation inside the central bin.
                delta = Math.max(-0.5, Math.min(0.5, delta));
            }
        }

        double peak =
                hist.getAxis().getBinCenter(maxBin)
                        + delta * binWidth;

        // 6. Find FWHM using background-subtracted height

        double halfHeight = background + 0.5 * peakHeight;

        int leftCrossing = maxBin;
        int rightCrossing = maxBin;

        while (leftCrossing > firstBin
                && smooth[leftCrossing] >= halfHeight) {
            leftCrossing--;
        }

        while (rightCrossing < lastBin
                && smooth[rightCrossing] >= halfHeight) {
            rightCrossing++;
        }

        double sigma = 15.0;

        if (leftCrossing < maxBin && rightCrossing > maxBin) {

            double leftX =
                    hist.getAxis().getBinCenter(leftCrossing);

            double rightX =
                    hist.getAxis().getBinCenter(rightCrossing);

            double fwhm = rightX - leftX;

            if (fwhm > 0.0) {
                sigma = fwhm / 2.35482;
            }
        }

        // Prevent an unrealistically narrow or broad guide curve.
        sigma = Math.max(3.0, Math.min(100.0, sigma));

        // 7. Build an approximate Gaussian guide curve

        double fitMin = Math.max(SEARCH_MIN, peak - 3.0 * sigma);
        double fitMax = Math.min(SEARCH_MAX, peak + 3.0 * sigma);

        F1D guide = new F1D(
                "peakGuide_" + name,
                "[bg] + [amp]*gaus(x,[mean],[sigma])",
                fitMin,
                fitMax
        );

        guide.setParameter(0, background);
        guide.setParameter(1, peakHeight);
        guide.setParameter(2, peak);
        guide.setParameter(3, sigma);
        // 8. Validate peak
        boolean accepted =
                Double.isFinite(peak)
                        && Double.isFinite(sigma)
                        && peak >= SEARCH_MIN
                        && peak <= SEARCH_MAX
                        && peakHeight > 0.0
                        && totalCounts >= 0.0;

        System.out.printf(
                java.util.Locale.US,
                "[PEAK] %s | Entries=%.0f | Peak=%.3f ns | "
                        + "Sigma(FWHM)=%.3f ns | Background=%.2f | %s%n",
                name,
                totalCounts,
                peak,
                sigma,
                background,
                accepted ? "ACCEPTED" : "REJECTED"
        );

        return new GaussianFitResult(
                guide,
                peak,
                peak,
                sigma,
                accepted
        );
    }
    private void createWireHistogramsIfNeeded(String key) {
        if (!clustMap.containsKey(key)) {
            H1F histogram = new H1F("hClust_" + key,
                    "Cluster Timing " + key, WIRE_HIST_BINS,
                    WIRE_HIST_MIN, WIRE_HIST_MAX);
            histogram.setTitleX("LeadTime - StartTime (ns)");
            histogram.setTitleY("Counts");
            clustMap.put(key, histogram);
        }
    }
    private void processFileAndFillHistograms(String filename) throws Exception {
        System.out.println("Processing HIPO file for per-wire clustered timing histograms: " + filename);
        HipoDataSource rdr = new HipoDataSource();
        rdr.open(filename);

        int localEventCounter = 0;

        Map<Integer, List<HitProxy>> proxyMap = new HashMap<>();
        Set<Long> clusteredHitIDs = new HashSet<>();

        while (rdr.hasEvent()) {
            DataEvent event = rdr.getNextEvent();
            localEventCounter++;
            proxyMap.clear();

            clusteredHitIDs.clear();

            if (!event.hasBank("AHDC::adc") || !event.hasBank("REC::Event")) continue;

            DataBank adcBank = event.getBank("AHDC::adc");
            DataBank recEventBank = event.getBank("REC::Event");
            float startTime = safeGetFloat(recEventBank, "startTime", 0);

            double vz = 0.0;
            if (event.hasBank("REC::Particle")) {
                DataBank recPartBank = event.getBank("REC::Particle");
                if (recPartBank.rows() > 0)
                    vz = recPartBank.getFloat("vz", 0);
            }
            double vz_corr = vz - 5.0;

            for (int i = 0; i < adcBank.rows(); i++) {
                int layer = safeGetInt(adcBank, "layer", i);
                int component = safeGetInt(adcBank, "component", i);
                float leadTime = safeGetFloat(adcBank, "leadingEdgeTime", i);
                short wfType = safeGetShort(adcBank, "wfType", i);
                // ADC-quality quantities
                int adc = safeGetInt(adcBank, "ADC", i);
                float ped = safeGetFloat(adcBank, "ped", i);
                float tot = safeGetFloat(adcBank, "timeOverThreshold", i);

                if ( wfType == 3|| wfType == 4 || wfType == 5) continue;
                // Use the precomputed wire geometry.
                double[] geom = wireGeomCache.get(layer + "_" + component);
                if (geom == null) continue;

                double p1x = geom[0], p1y = geom[1], p1z = geom[2];
                double p2x = geom[3], p2y = geom[4];
                double dz = geom[6];

                if (Math.abs(dz) < 1e-6) continue;

                double q = (vz_corr - p1z) / dz;

                if (q < 0 || q > 1) continue;

                String key = layer + "_" + component;
                int trackid = -1;

                Point3D expected = new Point3D(
                        p1x + q * (p2x - p1x),
                        p1y + q * (p2y - p1y),
                        vz_corr
                );
                HitProxy hit = new HitProxy(
                        expected,
                        leadTime - startTime,
                        layer,
                        component,
                        leadTime,
                        startTime,
                        adc,
                        ped,
                        tot,
                        trackid
                );
                proxyMap.computeIfAbsent(layer, k -> new ArrayList<>()).add(hit);
            }
            List<List<HitProxy>> clustersProxy = findClustersGeneric(proxyMap);
            // Fill per-wire clustered timing histograms for T0 extraction.
            for (List<HitProxy> cluster : clustersProxy) {
                if (cluster.isEmpty()) continue;
                for (HitProxy h : cluster) {
                    long hitID = hitID(h);
                    clusteredHitIDs.add(hitID);
                }
            }
            for (List<HitProxy> layerHits : proxyMap.values()) {

                for (HitProxy h : layerHits) {

                    String key = h.layer + "_" + h.wire;

                    long hitID = hitID(h);

                    boolean passADC = h.ADC > 500;
                    boolean passPed = h.ped < 300;
                    boolean passTOT = h.tot > 1;

                    if (clusteredHitIDs.contains(hitID)
                            && passADC
                            && passPed
                            && passTOT) {

                        createWireHistogramsIfNeeded(key);
                        clustMap.get(key).fill(h.time());
                    }
                }
            }
            if (localEventCounter % 10000 == 0) {
                System.out.println("Processed " + localEventCounter + " events...");
            }
        }
        rdr.close();

        System.out.println("Finished processing " + localEventCounter + " events.");
        System.out.println("Histogram processing complete. Starting CCDB T0 extraction...");
    }
    private List<List<HitProxy>> findClustersGeneric(Map<Integer, List<HitProxy>> hitsByLayer) {

        List<List<HitProxy>> clusters = new ArrayList<>();

        List<Integer> layers = new ArrayList<>(hitsByLayer.keySet());
        Collections.sort(layers);

        Set<Long> used = new HashSet<>();

        for (int i = 0; i < layers.size(); i++) {
            int layer1 = layers.get(i);

            int superlayer1 = layer1 / 10;

            if (superlayer1 > 2) continue;

            List<HitProxy> hits1 = hitsByLayer.get(layer1);
            if (hits1 == null) continue;

            for (int j = i + 1; j < layers.size(); j++) {

                int layer2 = layers.get(j);

                int superlayer2 = layer2 / 10;

                if (superlayer2 > 2) continue;

                // Do not seed using two layers from the same superlayer.
                if (superlayer1 == superlayer2) continue;

                List<HitProxy> hits2 = hitsByLayer.get(layer2);
                if (hits2 == null) continue;

                for (HitProxy h1 : hits1) {
                    for (HitProxy h2 : hits2) {

                        long id1 = hitID(h1);
                        long id2 = hitID(h2);

                        if (used.contains(id1) || used.contains(id2)) continue;

                        double dtSeed = h2.time() - h1.time();
                        if (Math.abs(dtSeed) > 150) continue;
                        // --- build direction ---
                        Vector3D dir = new Vector3D(h2.pos.x() - h1.pos.x(), h2.pos.y() - h1.pos.y(), 0);
                        dir.unit();  // normalize in-place

                        List<HitProxy> cluster = new ArrayList<>();
                        cluster.add(h1);
                        cluster.add(h2);

                        Set<Long> tempUsed = new HashSet<>();
                        tempUsed.add(id1);
                        tempUsed.add(id2);
                        // --- grow cluster ---
                        for (int k = j + 1; k < layers.size(); k++) {

                            int nextLayer = layers.get(k);
                            List<HitProxy> candidates = hitsByLayer.get(nextLayer);
                            if (candidates == null) continue;

                            List<HitProxy> matches = findBestCandidate(h1, dir, candidates);

                            for (HitProxy best : matches) {
                                long idb = hitID(best);

                                if (!used.contains(idb)) {
                                    cluster.add(best);
                                    tempUsed.add(idb);
                                }
                            }
                        }
                        // --- quality cut ---
                        if (cluster.size() >= MIN_HITS && countSuperlayersProxy(cluster) >= MIN_SUPERLAYERS) {
                            clusters.add(cluster);
                            used.addAll(tempUsed);
                        }
                    }
                }
            }
        }
        return clusters;
    }
    private List<HitProxy> findBestCandidate(
            HitProxy seed,
            Vector3D dir,
            List<HitProxy> candidates) {
        //HitProxy best = null;
        double bestScore = Double.MAX_VALUE;
        List<HitProxy> best = new ArrayList<>();
        // Precomputed once per seed instead of once per candidate.
        double phiRef = seed.phi;
        for (HitProxy c : candidates) {
            // --- timing cut ---
            double dt = c.time() - seed.time();
            if (Math.abs(dt) > 150) continue;
            double phiCand = c.phi;
            double dphi = Math.atan2(Math.sin(phiRef - phiCand), Math.cos(phiRef - phiCand));
            if (Math.abs(dphi) > Math.toRadians(25)) continue;
            // --- distance to track (IMPORTANT) ---
            Vector3D v = new Vector3D(c.pos.x() - seed.pos.x(), c.pos.y() - seed.pos.y(), 0);
            double dist = v.cross(dir).mag(); // perpendicular distance
            //double dist = Math.sqrt(x_dist + y_dist);
            if (dist > 20.0) continue; // mm-scale cut (tune this!)
            // --- scoring ---
            double score = dist + Math.abs(dt) +  Math.abs(dphi) ;

            if (score < bestScore) {
                bestScore = score;
                best.clear();
                best.add(c);
            }
        }
        return best;
    }
    private long hitID(HitProxy h) {

        long layer = h.layer;
        long wire = h.wire;
        long time = Math.round(h.time() * 1000.0);

        return (layer << 48) ^ (wire << 32) ^ (time & 0xFFFFFFFFL);
    }

    private int countSuperlayersProxy(List<HitProxy> cluster) {
        Set<Integer> superlayers = new HashSet<>();
        for (HitProxy h : cluster) superlayers.add(h.layer / 10);
        return superlayers.size();
    }
    private static class HitProxy {
        Point3D pos;
        double time;
        int layer;
        int wire;
        float leadTime;
        float startTime;
        int ADC;
        float ped;
        float tot;
        int trackid;
        double phi;
        HitProxy(Point3D p, double time, int layer, int wire, float lt, float st, int adc, float ped, float tot, int trackid) {

            this.pos = p;
            this.time = time;
            this.layer = layer;
            this.wire = wire;
            this.leadTime = lt;
            this.startTime = st;
            this.ADC = adc;
            this.ped = ped;
            this.tot = tot;
            this.trackid = trackid;
            this.phi = Math.atan2(p.y(), p.x());
        }
        double time() {
            return time;
        }
    }
    private static int safeGetInt(DataBank bank, String col, int row) {
        try {
            return bank.getInt(col, row);
        } catch (Exception ex) {
            return 0;
        }
    }
    private static float safeGetFloat(DataBank bank, String col, int row) {
        try {
            return bank.getFloat(col, row);
        } catch (Exception ex) {
            return 0f;
        }
    }
    private static short safeGetShort(DataBank bank, String col, int row) {
        try {
            return bank.getShort(col, row);
        } catch (Exception ex) {
            return 0;
        }
    }
    // --- main
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                new AHDC_T0_Calibration_Tool2();
            } catch (Exception e) {
                e.printStackTrace();
                JOptionPane.showMessageDialog(null, e.getMessage(),
                        "Unable to start AHDC T0 Calibration Tool", JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}