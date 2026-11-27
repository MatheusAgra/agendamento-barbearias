# daily-snapshot-catchup-and-chart-alignment Specification

## Purpose
TBD - created by archiving change fix-revenue-chart-and-daily-catchup. Update Purpose after archive.

## Requirements

### Requirement: Missed closed business days are backfilled using the previous day's saved revenue
When the server starts or runs the daily revenue capture in both development and production, any closed business date (`America/Sao_Paulo`) without a stored daily snapshot after the latest recorded reference MUST be recorded in `daily_platform_snapshots` with the recurring revenue from the previous day.

#### Scenario: Server restarts after being offline across multiple days
- **WHEN** the latest stored daily snapshot is from 15 November with recurring revenue of R$ 23.541,59 and the server starts or runs capture on 20 November
- **THEN** the server records daily snapshots for 16, 17, 18, and 19 November with R$ 23.541,59 without overwriting any already stored date

#### Scenario: Daily table starts empty while a previous monthly snapshot exists
- **WHEN** `daily_platform_snapshots` has no rows, the latest monthly snapshot is for October with R$ 23.541,59, and the current business date is 20 November
- **THEN** the server records daily snapshots from 1 November through 19 November with R$ 23.541,59 inside the retention window

#### Scenario: Fresh platform without any prior snapshot
- **WHEN** neither `daily_platform_snapshots` nor `monthly_platform_snapshots` has any prior snapshot
- **THEN** the server does not fabricate historical daily values for past dates before daily capture begins

#### Scenario: Normal midnight closing capture
- **WHEN** the scheduled capture runs at `00:00` (`America/Sao_Paulo`)
- **THEN** any earlier missed days are filled with the previous day's saved revenue and the business date that just closed is recorded with the live active recurring revenue

### Requirement: Chart focus markers and month labels align at the start of each month
Monthly history points, X-axis month labels, and visible focus markers on the revenue chart MUST be placed at the start of each month (`YYYY-MM-01`, or the first available date of that month) so each focus marker sits vertically aligned with its month label.

#### Scenario: Render monthly and daily points across months
- **WHEN** the chart renders months such as August, September, October, and November
- **THEN** the focus markers and month labels (`ago`, `set`, `out`, `nov`) are positioned at the start of each month (`01/08`, `01/09`, `01/10`, `01/11`) rather than in the middle or end of the month

#### Scenario: Inspect daily points between month starts
- **WHEN** a user moves the pointer or keyboard focus along daily points within a month
- **THEN** the tooltip displays the exact daily date and value while keeping visible focus dots only at each month's start

### Requirement: Chart horizontal axis ends at the last recorded data point
The revenue chart MUST end its horizontal time axis at the last date that has a recorded value, avoiding empty space on the right when no later records exist.

#### Scenario: Latest recorded point precedes the end of the nominal window
- **WHEN** no data points with values exist after a given date in the selected period
- **THEN** the chart stops the horizontal axis at that last recorded date without rendering trailing blank space to the right
