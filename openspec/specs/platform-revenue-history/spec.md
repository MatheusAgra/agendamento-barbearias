# platform-revenue-history Specification

## Purpose
TBD - created by archiving change add-daily-revenue-chart-history. Update Purpose after archive.

## Requirements

### Requirement: The platform records daily recurring revenue snapshots
The platform MUST record one value per business date for the sum of monthly prices of active subscriptions, using `America/Sao_Paulo` as the date boundary. The value MUST represent monthly recurring revenue, not cash received on that date.

#### Scenario: Capture a completed business date
- **WHEN** the daily capture runs at the close of a business date
- **THEN** the platform stores one snapshot for that date with the recurring revenue calculated from active subscriptions

#### Scenario: The daily capture is retried
- **WHEN** the capture for a business date runs more than once
- **THEN** the platform keeps no more than one snapshot for that date

### Requirement: Daily snapshots follow the requested retention window
The platform MUST retain daily snapshots from the first day of the month three months before the current business month through the current business date, and MUST remove older daily snapshots. Daily history MUST begin at deployment; the platform MUST NOT invent or backfill unavailable daily values from monthly snapshots.

#### Scenario: Retention advances into a new month
- **WHEN** the current business month changes
- **THEN** the platform retains dates beginning on the first day of the month three months earlier and removes older daily snapshots

#### Scenario: A daily value predates deployment
- **WHEN** the selected chart period includes a date before daily capture began
- **THEN** the platform shows only existing monthly data for that earlier period and does not create a daily value

### Requirement: The overview provides daily values and a live value for today
The platform overview MUST return daily snapshots for the retained period and the current recurring revenue calculated when the overview is requested. Missing dates MUST remain missing rather than being estimated or interpolated.

#### Scenario: Load current overview data
- **WHEN** the platform overview is requested
- **THEN** the response includes stored daily values in the retention window and the current recurring revenue for today

#### Scenario: A daily capture is missing
- **WHEN** no snapshot exists for a business date
- **THEN** the chart leaves a gap for that date and does not display an estimated value

### Requirement: The revenue chart offers a three-month calendar window by default
The chart MUST offer “3 meses”, “6 meses”, and “12 meses”, and MUST select “3 meses” initially. “3 meses” MUST show the period from the first day of the month three months before the current month through today. The six- and twelve-month views MUST use daily values where they exist and retain the available monthly values for older periods.

#### Scenario: Open the overview for the first time
- **WHEN** the revenue chart is displayed without a prior period selection
- **THEN** “3 meses” is selected and daily values are shown from the first day of the month three months ago through today, limited to available history

#### Scenario: View the three-month window during the month
- **WHEN** the current date is 15 October and a user selects “3 meses”
- **THEN** the chart covers 1 July through 15 October and shows the exact date range

#### Scenario: Select six or twelve months
- **WHEN** a platform user selects “6 meses” or “12 meses”
- **THEN** the chart shows monthly history before the retained daily period and daily history within the retained period, without duplicate monthly points

### Requirement: The chart displays daily values without daily marker dots
The chart MUST show a tooltip with the exact date and recurring revenue for the daily point under the pointer. It MUST show visible markers only at monthly closing points. Touch and keyboard users MUST be able to inspect the same daily values.

#### Scenario: Point to a daily segment
- **WHEN** a platform user points to a daily point or its line segment
- **THEN** the tooltip shows that business date and its recurring revenue amount

#### Scenario: Inspect a date without a pointer
- **WHEN** a platform user navigates the chart by keyboard or touch
- **THEN** the selected date and recurring revenue are available without adding visible dots for each day

#### Scenario: Display monthly markers
- **WHEN** the chart includes multiple daily values within a month
- **THEN** it displays one visible marker at the last available value for that month and no markers for the other days

### Requirement: The chart fills the area under the revenue line
The chart MUST fill the area beneath each valid line segment with a low-opacity blue color that fades toward the chart baseline. The fill MUST stop at missing data and MUST NOT imply values across gaps.

#### Scenario: Draw a continuous daily series
- **WHEN** adjacent daily values are available
- **THEN** the area below their line segment uses the subtle blue fill

#### Scenario: Draw a series with a missing date
- **WHEN** a daily value is missing between recorded dates
- **THEN** the line and fill preserve a visible gap for that date
