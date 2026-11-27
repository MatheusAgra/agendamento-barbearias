import {
  useEffect,
  useId,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type KeyboardEvent,
  type PointerEvent,
} from 'react';
import type { OverviewData } from '../overview.types';
import {
  formatCompactCurrency,
  formatCurrency,
  formatMonth,
} from './overviewFormat';
import styles from './RevenueChart.module.css';

type MonthlyHistoryPoint = OverviewData['history'][number];
type DailyHistoryPoint = OverviewData['dailyHistory'][number];
type ChartPoint = {
  date: string;
  month: string;
  amountMinor: number | null;
  granularity: 'daily' | 'monthly';
};

interface RevenueChartProps {
  history: OverviewData['history'];
  dailyHistory: OverviewData['dailyHistory'];
  businessDate: string;
  currentRevenueMinor: number;
  months: 3 | 6 | 12;
  onMonthsChange: (months: 3 | 6 | 12) => void;
  loading?: boolean;
  failed?: boolean;
}

const HEIGHT = 170;
const PLOT = { left: 62, right: 18, top: 16, bottom: 28 };
const DAY_MS = 24 * 60 * 60 * 1000;

function parseDate(value: string) {
  return new Date(`${value}T00:00:00Z`);
}

function shiftMonth(value: string, amount: number) {
  const [year, month] = value.split('-').map(Number);
  return new Date(Date.UTC(year, month - 1 + amount, 1))
    .toISOString()
    .slice(0, 10);
}

function firstOfMonth(value: string) {
  return `${value.slice(0, 7)}-01`;
}

function lastOfMonth(value: string) {
  const [year, month] = value.split('-').map(Number);
  return new Date(Date.UTC(year, month, 0)).toISOString().slice(0, 10);
}

function formatExactDate(value: string) {
  return new Intl.DateTimeFormat('pt-BR', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    timeZone: 'UTC',
  }).format(parseDate(value));
}

function formatMonthYear(value: string) {
  return `${formatMonth(value)} ${value.slice(0, 4)}`;
}

function getRangeStart(businessDate: string, months: 3 | 6 | 12) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(businessDate)) return '';
  const offset = months === 3 ? 3 : months - 1;
  return shiftMonth(businessDate.slice(0, 7), -offset);
}

function buildChartPoints(
  history: MonthlyHistoryPoint[],
  dailyHistory: DailyHistoryPoint[],
  businessDate: string,
  currentRevenueMinor: number,
  rangeStart: string,
): ChartPoint[] {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(businessDate)) return [];

  const monthlyByMonth = new Map(history.map((point) => [point.month, point]));
  const dailyByDate = new Map(
    dailyHistory.map((point) => [point.date, point.amountMinor]),
  );
  const monthsWithDailyData = new Set(
    dailyHistory.map((point) => point.date.slice(0, 7)),
  );
  const currentMonth = businessDate.slice(0, 7);
  const firstDailyMonth = shiftMonth(currentMonth, -3).slice(0, 7);
  const points: ChartPoint[] = [];

  for (
    let monthStart = firstOfMonth(rangeStart);
    monthStart <= firstOfMonth(businessDate);
    monthStart = shiftMonth(monthStart.slice(0, 7), 1)
  ) {
    const month = monthStart.slice(0, 7);
    const monthEnd =
      month === currentMonth
        ? businessDate
        : lastOfMonth(monthStart);
    const monthlyPoint = monthlyByMonth.get(month);

    if (month < firstDailyMonth) {
      points.push({
        date: monthStart,
        month,
        amountMinor: monthlyPoint?.amountMinor ?? null,
        granularity: 'monthly',
      });
      continue;
    }

    const hasDailyData = monthsWithDailyData.has(month) || month === currentMonth;
    if (!hasDailyData) {
      points.push({
        date: monthStart,
        month,
        amountMinor: monthlyPoint?.amountMinor ?? null,
        granularity: 'monthly',
      });
      continue;
    }

    for (
      let date = monthStart;
      date <= monthEnd;
      date = new Date(parseDate(date).getTime() + DAY_MS)
        .toISOString()
        .slice(0, 10)
    ) {
      points.push({
        date,
        month,
        amountMinor:
          date === businessDate
            ? currentRevenueMinor
            : (dailyByDate.get(date) ?? null),
        granularity: 'daily',
      });
    }
  }

  let lastValidIndex = -1;
  for (let index = points.length - 1; index >= 0; index -= 1) {
    if (points[index].amountMinor !== null) {
      lastValidIndex = index;
      break;
    }
  }

  return lastValidIndex >= 0 ? points.slice(0, lastValidIndex + 1) : points;
}

function niceStep(raw: number): number {
  if (!Number.isFinite(raw) || raw <= 0) return 1;
  const magnitude = 10 ** Math.floor(Math.log10(raw));
  const normalized = raw / magnitude;
  const factor =
    normalized <= 1 ? 1 : normalized <= 2 ? 2 : normalized <= 5 ? 5 : 10;
  return factor * magnitude;
}

function getYRange(points: ChartPoint[]): {
  min: number;
  max: number;
  ticks: number[];
} {
  const values = points.flatMap((point) =>
    point.amountMinor === null ? [] : [point.amountMinor / 100],
  );
  if (values.length === 0)
    return { min: 0, max: 1, ticks: [0, 0.25, 0.5, 0.75, 1] };

  const low = Math.min(...values);
  const high = Math.max(...values);
  const step = niceStep((high - low || Math.abs(high) || 1) / 4);
  const min = low === high && low === 0 ? 0 : Math.floor(low / step) * step;
  const max = Math.max(
    min + step,
    Math.ceil((high + step * 0.5) / step) * step,
  );
  const ticks: number[] = [];

  for (
    let tick = min;
    tick <= max + step * 0.001 && ticks.length < 7;
    tick += step
  ) {
    ticks.push(Number(tick.toPrecision(10)));
  }

  if (ticks.length < 2) ticks.push(max);
  return { min, max, ticks };
}

export function RevenueChart({
  history,
  dailyHistory,
  businessDate,
  currentRevenueMinor,
  months,
  onMonthsChange,
  loading = false,
  failed = false,
}: RevenueChartProps) {
  const chartRef = useRef<HTMLDivElement>(null);
  const [chartWidth, setChartWidth] = useState(700);
  const [activeDate, setActiveDate] = useState(businessDate);
  const titleId = useId();
  const tooltipId = `${titleId}-tooltip`;
  const gradientId = `revenue-fill-${titleId.replace(/[^a-zA-Z0-9_-]/g, '')}`;
  const rangeStart = getRangeStart(businessDate, months);
  const points = useMemo(
    () =>
      buildChartPoints(
        history,
        dailyHistory,
        businessDate,
        currentRevenueMinor,
        rangeStart,
      ),
    [
      history,
      dailyHistory,
      businessDate,
      currentRevenueMinor,
      rangeStart,
    ],
  );
  const hasData = points.some((point) => point.amountMinor !== null);

  const firstPointDate = points[0]?.date ?? rangeStart;
  const lastPointDate = points.at(-1)?.date ?? businessDate;

  useEffect(() => {
    if (lastPointDate) setActiveDate(lastPointDate);
  }, [lastPointDate]);

  useLayoutEffect(() => {
    const element = chartRef.current;
    if (!element) return;
    const resize = () => setChartWidth(Math.max(260, element.clientWidth));
    resize();
    const observer = new ResizeObserver(resize);
    observer.observe(element);
    return () => observer.disconnect();
  }, [hasData]);

  const width = chartWidth;
  const plotWidth = width - PLOT.left - PLOT.right;
  const plotHeight = HEIGHT - PLOT.top - PLOT.bottom;
  const plotBottom = HEIGHT - PLOT.bottom;
  const startTime = firstPointDate ? parseDate(firstPointDate).getTime() : 0;
  const endTime = lastPointDate ? parseDate(lastPointDate).getTime() : 0;
  const dateSpan = Math.max(DAY_MS, endTime - startTime);
  const { min, max, ticks } = getYRange(points);
  const coords = points.map((point, index) => {
    const x =
      PLOT.left +
      ((parseDate(point.date).getTime() - startTime) / dateSpan) * plotWidth;
    const value = point.amountMinor === null ? null : point.amountMinor / 100;
    const y =
      value === null
        ? null
        : PLOT.top + ((max - value) / (max - min)) * plotHeight;
    return { point, index, x, y };
  });
  const validIndices = coords
    .filter((coord) => coord.y !== null)
    .map((coord) => coord.index);
  const activeIndex = coords.findIndex(
    (coord) => coord.point.date === activeDate && coord.y !== null,
  );
  const activePoint = activeIndex < 0 ? null : coords[activeIndex];

  const monthMarkerIndices = new Set<number>();
  const firstIndexByMonth = new Map<string, number>();
  coords.forEach(({ point, index }) => {
    if (point.amountMinor !== null && !firstIndexByMonth.has(point.month)) {
      firstIndexByMonth.set(point.month, index);
    }
  });
  firstIndexByMonth.forEach((index) => monthMarkerIndices.add(index));

  const segments: typeof coords[] = [];
  let currentSegment: typeof coords = [];
  for (const coord of coords) {
    if (coord.y === null) {
      if (currentSegment.length > 0) segments.push(currentSegment);
      currentSegment = [];
    } else {
      currentSegment.push(coord);
    }
  }
  if (currentSegment.length > 0) segments.push(currentSegment);

  const rangeStartMonth = firstPointDate.slice(0, 7);
  const endMonth = lastPointDate.slice(0, 7);
  const monthKeys: string[] = [];
  if (firstPointDate && lastPointDate) {
    for (
      let month = rangeStartMonth;
      month <= endMonth;
      month = shiftMonth(month, 1).slice(0, 7)
    ) {
      monthKeys.push(month);
    }
  }
  const labelStride = Math.max(1, Math.ceil(monthKeys.length / 6));
  const monthLabels = monthKeys
    .map((month, index) => {
      if (index % labelStride !== 0 && index !== monthKeys.length - 1)
        return null;
      const monthStart = `${month}-01`;
      const labelDate =
        monthStart < firstPointDate
          ? firstPointDate
          : monthStart > lastPointDate
            ? lastPointDate
            : monthStart;
      const x =
        PLOT.left +
        ((parseDate(labelDate).getTime() - startTime) / dateSpan) * plotWidth;
      const anchor = x > width - PLOT.right - 16 ? 'end' : 'middle';
      return {
        month,
        x,
        anchor,
      } as const;
    })
    .filter((label) => label !== null);

  function linePath(segment: typeof coords) {
    return segment
      .map(({ x, y }, index) => `${index === 0 ? 'M' : 'L'} ${x} ${y}`)
      .join(' ');
  }

  function areaPath(segment: typeof coords) {
    if (segment.length < 2) return null;
    const first = segment[0];
    const last = segment[segment.length - 1];
    return `${linePath(segment)} L ${last.x} ${plotBottom} L ${first.x} ${plotBottom} Z`;
  }

  function selectNearestPoint(clientX: number) {
    const rect = chartRef.current?.getBoundingClientRect();
    if (!rect || validIndices.length === 0) return;
    const svgX = ((clientX - rect.left) / rect.width) * width;
    const nearestIndex = validIndices.reduce((nearest, index) =>
      Math.abs(coords[index].x - svgX) < Math.abs(coords[nearest].x - svgX)
        ? index
        : nearest,
    );
    setActiveDate(coords[nearestIndex].point.date);
  }

  function handleKeyDown(event: KeyboardEvent<HTMLButtonElement>) {
    if (validIndices.length === 0) return;
    const activePosition = validIndices.indexOf(activeIndex);
    let nextPosition: number | null = null;
    if (event.key === 'ArrowRight')
      nextPosition = Math.min(
        validIndices.length - 1,
        Math.max(0, activePosition) + 1,
      );
    if (event.key === 'ArrowLeft')
      nextPosition = Math.max(0, Math.max(0, activePosition) - 1);
    if (event.key === 'Home') nextPosition = 0;
    if (event.key === 'End') nextPosition = validIndices.length - 1;
    if (nextPosition !== null) {
      event.preventDefault();
      setActiveDate(coords[validIndices[nextPosition]].point.date);
    }
  }

  function changeRange(range: 3 | 6 | 12) {
    setActiveDate(lastPointDate || businessDate);
    onMonthsChange(range);
  }

  const activeAccessibleLabel = !businessDate
    ? 'Carregando dados'
    : activePoint?.point.amountMinor === null
    ? 'Sem valor disponível para esta data'
    : activePoint?.point.granularity === 'monthly'
      ? `${formatMonthYear(activePoint.point.month)}: ${formatCurrency(activePoint.point.amountMinor!, 'BRL')}`
      : `${formatExactDate(activePoint?.point.date ?? businessDate)}: ${formatCurrency(activePoint?.point.amountMinor ?? currentRevenueMinor, 'BRL')}`;

  return (
    <section
      className={styles.panel}
      aria-labelledby={`${titleId}-title`}
      aria-busy={loading}
    >
      <div className={styles.header}>
        <div>
          <h2 className={styles.title} id={`${titleId}-title`}>
            Receita recorrente mensal
          </h2>
          <p className={styles.subtitle}>Evolução diária das assinaturas</p>
          {firstPointDate && lastPointDate ? (
            <p className={styles.dateRange}>
              {formatExactDate(firstPointDate)} – {formatExactDate(lastPointDate)}
            </p>
          ) : null}
        </div>
        <div
          className={styles.rangeControl}
          role="group"
          aria-label="Período do gráfico"
        >
          {([3, 6, 12] as const).map((range) => (
            <button
              className={styles.rangeButton}
              type="button"
              aria-pressed={months === range}
              key={range}
              onClick={() => changeRange(range)}
            >
              {range} meses
            </button>
          ))}
        </div>
      </div>

      {points.length === 0 || !hasData ? (
        <div className={styles.emptyState} role="status">
          {loading
            ? 'Carregando receita recorrente…'
            : failed
              ? 'Não foi possível carregar o histórico.'
              : points.length === 0
                ? 'Ainda não há histórico disponível.'
                : 'Sem valores disponíveis para o período selecionado.'}
        </div>
      ) : (
        <>
          <div
            className={styles.chartWrap}
            ref={chartRef}
            onPointerMove={(event: PointerEvent<HTMLDivElement>) =>
              selectNearestPoint(event.clientX)
            }
            onPointerLeave={(event: PointerEvent<HTMLDivElement>) => {
              if (
                event.pointerType !== 'touch' &&
                document.activeElement !==
                  chartRef.current?.querySelector('button')
              )
                setActiveDate('');
            }}
          >
            <svg
              className={styles.chart}
              viewBox={`0 0 ${width} ${HEIGHT}`}
              role="img"
              aria-label={`Gráfico de receita recorrente de ${formatExactDate(firstPointDate)} a ${formatExactDate(lastPointDate)}`}
              preserveAspectRatio="none"
            >
              <defs>
                <linearGradient id={gradientId} x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stopColor="var(--color-accent, #a5b8ff)" stopOpacity="0.24" />
                  <stop offset="70%" stopColor="var(--color-accent, #a5b8ff)" stopOpacity="0.08" />
                  <stop offset="100%" stopColor="var(--color-accent, #a5b8ff)" stopOpacity="0.01" />
                </linearGradient>
              </defs>

              {ticks.map((tick) => {
                const y = PLOT.top + ((max - tick) / (max - min)) * plotHeight;
                return (
                  <g key={tick}>
                    <line
                      className={styles.gridLine}
                      x1={PLOT.left}
                      x2={width - PLOT.right}
                      y1={y}
                      y2={y}
                    />
                    <text
                      className={styles.axisLabel}
                      x={PLOT.left - 12}
                      y={y + 4}
                      textAnchor="end"
                    >
                      {formatCompactCurrency(tick)}
                    </text>
                  </g>
                );
              })}

              {segments.map((segment, index) => {
                const area = areaPath(segment);
                return area ? (
                  <path className={styles.area} d={area} key={`area-${index}`} fill={`url(#${gradientId})`} />
                ) : null;
              })}

              {segments.map((segment, index) => (
                <path className={styles.line} d={linePath(segment)} key={`line-${index}`} />
              ))}

              {activePoint && activePoint.y !== null ? (
                <line
                  className={styles.activeGuide}
                  x1={activePoint.x}
                  x2={activePoint.x}
                  y1={PLOT.top}
                  y2={plotBottom}
                />
              ) : null}

              {coords.map(({ point, index, x, y }) => {
                if (y === null || !monthMarkerIndices.has(index)) return null;
                const active = activeIndex === index;
                return (
                  <circle
                    className={active ? styles.activeDot : styles.dot}
                    cx={x}
                    cy={y}
                    r={active ? 5 : 3.5}
                    key={`${point.date}-${index}`}
                  />
                );
              })}

              {monthLabels.map(({ month, x, anchor }) => (
                <text
                  className={styles.axisLabel}
                  x={x}
                  y={HEIGHT - 12}
                  textAnchor={anchor}
                  key={`${month}-label`}
                >
                  {formatMonth(month)}
                </text>
              ))}
            </svg>

            <button
              aria-label={`${activeAccessibleLabel}. Use as setas para navegar pelas datas.`}
              aria-describedby={
                activePoint && activePoint.point.amountMinor !== null
                  ? tooltipId
                  : undefined
              }
              className={styles.chartTarget}
              onClick={(event) => selectNearestPoint(event.clientX)}
              onFocus={() => {
                if (!activeDate && validIndices.length > 0)
                  setActiveDate(coords[validIndices.at(-1)!].point.date);
              }}
              onKeyDown={handleKeyDown}
              onPointerDown={(event) => selectNearestPoint(event.clientX)}
              style={{
                left: `${(PLOT.left / width) * 100}%`,
                right: `${(PLOT.right / width) * 100}%`,
                top: `${(PLOT.top / HEIGHT) * 100}%`,
                bottom: `${(PLOT.bottom / HEIGHT) * 100}%`,
              }}
              type="button"
            >
              <span className={styles.srOnly}>
                Selecionar um ponto do gráfico. Data atual: {activeAccessibleLabel}.
                Use as setas para navegar pelas datas.
              </span>
            </button>

            {activePoint &&
              activePoint.y !== null &&
              activePoint.point.amountMinor !== null ? (
                <div
                  className={styles.tooltip}
                  id={tooltipId}
                  role="tooltip"
                  style={{
                    left: `${Math.min(width - 110, Math.max(110, activePoint.x))}px`,
                    top: `${(activePoint.y / HEIGHT) * 100}%`,
                  }}
                >
                  <span>
                    {activePoint.point.granularity === 'monthly'
                      ? formatMonthYear(activePoint.point.month)
                      : formatExactDate(activePoint.point.date)}
                  </span>
                  <strong>
                    {formatCurrency(activePoint.point.amountMinor, 'BRL')}
                  </strong>
                </div>
              ) : null}
          </div>

          <details className={styles.dataDisclosure}>
            <summary>Ver valores em tabela</summary>
            <div className={styles.tableScroll}>
              <table className={styles.dataTable}>
                <caption className={styles.srOnly}>
                  Valores de receita recorrente do período selecionado
                </caption>
                <thead>
                  <tr>
                    <th scope="col">Data</th>
                    <th scope="col">Valor</th>
                  </tr>
                </thead>
                <tbody>
                  {points.map((point, index) => (
                    <tr key={`${point.date}-${index}`}>
                      <th scope="row">
                        {point.granularity === 'monthly'
                          ? formatMonthYear(point.month)
                          : formatExactDate(point.date)}
                      </th>
                      <td>
                        {point.amountMinor === null
                          ? 'Sem dados'
                          : formatCurrency(point.amountMinor, 'BRL')}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </details>
        </>
      )}
    </section>
  );
}
