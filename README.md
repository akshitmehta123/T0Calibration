# AHDC T0 Calibration Tool

## Overview

The **AHDC T0 Calibration Tool** is a Java-based application developed for extracting per-wire time-zero (T0) calibration values for the Alert High-Voltage Drift Chamber (AHDC) detector in the CLAS12 experiment.

The application processes HIPO data files, constructs timing histograms for individual detector wires, identifies timing peaks, calculates timing offsets using two different methods, and exports the resulting calibration tables in a CCDB-compatible text format.

A graphical user interface (GUI) is provided to simplify input file selection, output directory selection, calibration execution, and monitoring of the processing progress.

## Features

- **Graphical User Interface:** Select input HIPO files and output directories through a Java Swing interface.
- **Detector Geometry Initialization:** Loads AHDC detector geometry using the CLAS12 geometry framework and `DatabaseConstantProvider`.
- **Geometry Caching:** Precomputes and caches wire geometry to reduce repeated detector geometry calculations and improve processing performance.
- **HIPO Data Processing:** Reads AHDC detector information from HIPO event files.
- **Hit Selection:** Applies ADC, pedestal, and time-over-threshold (TOT) requirements to select suitable detector hits.
- **Cluster Reconstruction:** Groups geometrically and temporally compatible hits into candidate clusters.
- **Per-Wire Timing Histograms:** Constructs timing distributions for individual AHDC wires.
- **Peak Identification:** Uses histogram smoothing and parabolic interpolation to estimate timing peak positions.
- **75% Leading-Edge Method:** Determines the rising-edge crossing corresponding to 75% of the smoothed peak height.
- **Dual T0 Extraction:** Generates two independent T0 calibration tables using different timing definitions.
- **Progress Monitoring:** Displays processing messages and progress information in the GUI.

## Calibration Methods

Two independent methods are used to determine the T0 values for each detector wire.

### 1. Peak-Based Method

The first method determines the timing peak of the wire's timing distribution.

The procedure is:

1. Construct the timing histogram for each wire.
2. Smooth the histogram using a three-bin moving average.
3. Identify the maximum of the smoothed distribution within the search interval.
4. Estimate the peak position using parabolic interpolation around the maximum.
5. Apply the timing offset.

The final calibration value is calculated as:

\[
T_0^{\mathrm{peak}} = T_{\mathrm{peak}} - 60\ \mathrm{ns}
\]

### 2. 75% Leading-Edge Method

The second method determines the rising-edge crossing at 75% of the smoothed peak height.

The procedure is:

1. Smooth the timing histogram using a three-bin moving average.
2. Identify the maximum of the smoothed distribution.
3. Calculate 75% of the peak height.
4. Find the rising-edge crossing corresponding to this height.
5. Interpolate between adjacent histogram bins to obtain the crossing position.
6. Apply the timing offset.

The final calibration value is calculated as:

\[
T_0^{75\%} = T_{75\%} - 40\ \mathrm{ns}
\]

Both methods are applied independently to the wire timing distributions.

## Detector and Data Selection

The current implementation uses the following selection requirements:

| Parameter | Requirement |
|---|---|
| Minimum cluster hits | 7 |
| Minimum superlayers | 4 |
| Timing histogram bins | 200 |
| Timing histogram range | 0–800 ns |
| Peak search range | 150–500 ns |
| Accepted peak width (sigma) | 3–100 ns |
| ADC | Greater than 500 |
| Pedestal | Less than 300 |
| TOT | Greater than 1 |
| Excluded waveform types | 3, 4, and 5 |
| Maximum cluster timing difference | 150 ns |
| Maximum angular difference | 25 degrees |
| Maximum candidate distance | 20 mm |

The program uses the following HIPO banks:

- `AHDC::adc`
- `REC::Event`
- `REC::Particle` (when available)

The event start time is obtained from `REC::Event`, while the reconstructed vertex position is obtained from `REC::Particle` when available.

The timing quantity used for the histograms is:

\[
t = \mathrm{LeadTime} - \mathrm{StartTime}
\]

## Output Files

For an input HIPO file named:

`example.hipo`

The application generates two calibration tables in the selected output directory.

| Output file | Calibration method |
|---|---|
| `example_T0_peakMinus60.txt` | Peak position − 60 ns |
| `example_T0_75percentMinus40.txt` | 75% leading-edge crossing − 40 ns |

Each table contains the following columns:

```text
#& sector layer component t0 dt0 extra1 extra2 chi2ndf
```

The columns represent:

- `sector`: AHDC sector number.
- `layer`: Detector layer identifier.
- `component`: Wire number within the layer.
- `t0`: Extracted time-zero calibration value.
- `dt0`: Uncertainty field.
- `extra1`: Additional calibration field.
- `extra2`: Additional calibration field.
- `chi2ndf`: Chi-square per degree of freedom.

In the current implementation, the additional fields are initialized to zero.

**Note:** The output filenames above describe the intended naming convention. The current Java source still contains the older filename suffixes `peakMinus50` and `75percentMinus35`; update those strings in the source code to match the actual offsets of 60 ns and 40 ns.

## Software Requirements

The application depends on the CLAS12 software environment.

Required components include:

- Java Development Kit (JDK).
- CLAS12 coatjava libraries.
- HIPO data I/O libraries.
- GROOT histogramming and fitting libraries.
- CLAS12 detector geometry libraries.
- CLAS12 CCDB utilities.

Important Java packages used include:

```java
org.jlab.io.hipo
org.jlab.io.base
org.jlab.groot.data
org.jlab.groot.math
org.jlab.geom.detector.alert.AHDC
org.jlab.detector.calib.utils
```

A standard Java installation alone is insufficient because the application requires the CLAS12-specific libraries and detector geometry.

## Project Structure

The Java source belongs to the following package:

```java
package org.clas.modules.analysis;
```

A suggested project structure is:

```text
AHDC_T0_Calibration/
│
├── README.md
│
└── src/
    └── org/
        └── clas/
            └── modules/
                └── analysis/
                    └── AHDC_T0_Calibration_Tool2.java
```

The directory structure should match the package declaration in the Java source.

## How to Run

### Step 1: Set Up the CLAS12 Environment

Make sure the CLAS12 coatjava environment is installed and configured.

The required CLAS12 libraries must be available in the project's classpath.

### Step 2: Add the Java Source

Place:

```text
AHDC_T0_Calibration_Tool2.java
```

inside:

```text
org/clas/modules/analysis/
```

### Step 3: Compile the Application

Compile the Java source using the CLAS12 libraries and dependencies configured in your environment.

The exact compilation command depends on your CLAS12 installation and project configuration.

### Step 4: Launch the Application

Run the main class:

```text
org.clas.modules.analysis.AHDC_T0_Calibration_Tool2
```

The AHDC T0 Calibration Tool GUI will appear.

### Step 5: Select the Input File

Click **Browse** next to the input HIPO file field and select the desired `.hipo` file.

### Step 6: Select the Output Directory

Choose the directory where the calibration tables should be saved.

### Step 7: Run Calibration

Click:

**Run Calibration and Export CCDB Tables**

The application will:

1. Initialize the wire histograms.
2. Process the HIPO events.
3. Apply hit selection requirements.
4. Reconstruct candidate clusters.
5. Fill per-wire timing histograms.
6. Determine timing peaks.
7. Calculate T0 values using both methods.
8. Export the calibration tables.

Processing messages are displayed in the application log.

Large HIPO files may require several hours to process, depending on the dataset and available computing resources.

## Performance Optimization

To improve processing efficiency, the application precomputes AHDC wire geometry before processing events.

The geometry information is stored in a cache, allowing the program to retrieve wire endpoint coordinates without repeatedly traversing the detector geometry hierarchy.

This is particularly useful when processing large HIPO datasets containing millions of events.

The application also uses `SwingWorker` to execute the calibration process in the background, keeping the graphical interface responsive during processing.

## Important Implementation Notes

- The current source skips wires that fail the peak-quality requirements.
- A mean/median fallback T0 value for rejected or insufficient-statistics wires is not currently implemented.
- The current histogram entry check uses `entries < 0.0`, which does not establish a meaningful minimum-hit requirement. A positive threshold should be implemented if a minimum number of entries is required.
- The 75% leading-edge method is evaluated only after the peak-quality checks pass.
- The output filename suffixes and GUI description should be updated to reflect the current 60 ns and 40 ns offsets.
- The exported calibration tables should be validated before being used as final detector calibration constants.

## Author and Project

**Project:** AHDC T0 Calibration Tool  
**Experiment:** CLAS12  
**Detector:** Alert High-Voltage Drift Chamber (AHDC)  
**Language:** Java  
**Application:** Java Swing GUI

## License

License and redistribution terms should be established according to the applicable university, research group, and CLAS12 collaboration requirements before public distribution.
