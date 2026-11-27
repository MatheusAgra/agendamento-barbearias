import { Icon } from '../../shared/components/Icon';
import type { BusinessHourDay, DayOfWeek } from './barbershopApi';
import { DAY_OF_WEEK_LIST } from './catalogHelpers';
import styles from './BusinessHoursEditor.module.css';

type BusinessHoursEditorProps = {
  days: BusinessHourDay[];
  disabled?: boolean;
  compact?: boolean;
  errors?: Partial<Record<DayOfWeek, string>>;
  idPrefix: string;
  onChange: (nextDays: BusinessHourDay[]) => void;
};

export function BusinessHoursEditor({
  days,
  disabled = false,
  compact = false,
  errors,
  idPrefix,
  onChange,
}: BusinessHoursEditorProps) {
  function updateDay(
    dayOfWeek: DayOfWeek,
    updater: (current: BusinessHourDay) => BusinessHourDay,
  ) {
    onChange(
      days.map((item) =>
        item.dayOfWeek === dayOfWeek ? updater(item) : item,
      ),
    );
  }

  function handleToggleOpen(day: BusinessHourDay) {
    if (disabled) return;
    updateDay(day.dayOfWeek, (current) => {
      if (current.isOpen) {
        return {
          dayOfWeek: current.dayOfWeek,
          isOpen: false,
          openTime: null,
          closeTime: null,
          breakStartTime: null,
          breakEndTime: null,
        };
      }
      return {
        dayOfWeek: current.dayOfWeek,
        isOpen: true,
        openTime: current.openTime || '09:00',
        closeTime: current.closeTime || (current.dayOfWeek === 6 ? '18:00' : '19:00'),
        breakStartTime: current.breakStartTime,
        breakEndTime: current.breakEndTime,
      };
    });
  }

  function handleToggleBreak(day: BusinessHourDay, enabled: boolean) {
    if (disabled) return;
    updateDay(day.dayOfWeek, (current) => {
      if (!enabled) {
        return {
          ...current,
          breakStartTime: null,
          breakEndTime: null,
        };
      }
      return {
        ...current,
        breakStartTime: current.breakStartTime || '12:00',
        breakEndTime: current.breakEndTime || '13:00',
      };
    });
  }

  function handleCopyMondayToWeekdays() {
    if (disabled) return;
    const monday = days.find((item) => item.dayOfWeek === 1);
    if (!monday) return;
    onChange(
      days.map((item) => {
        if (item.dayOfWeek >= 2 && item.dayOfWeek <= 5) {
          return {
            ...monday,
            dayOfWeek: item.dayOfWeek,
          };
        }
        return item;
      }),
    );
  }

  const monday = days.find((item) => item.dayOfWeek === 1);

  return (
    <div className={`${styles.editor} ${compact ? styles.compact : ''}`}>
      <div className={styles.toolbar}>
        <p className={styles.toolbarHint}>
          Horários considerados no fuso de Brasília.
        </p>
        <button
          className={styles.copyButton}
          disabled={disabled || !monday}
          onClick={handleCopyMondayToWeekdays}
          type="button"
        >
          <Icon name="copy" size={14} strokeWidth={1.6} />
          <span>Aplicar horário de segunda aos dias úteis (Ter–Sex)</span>
        </button>
      </div>

      <div className={styles.daysList}>
        {DAY_OF_WEEK_LIST.map(({ dayOfWeek, label, shortLabel }) => {
          const day = days.find((item) => item.dayOfWeek === dayOfWeek) ?? {
            dayOfWeek,
            isOpen: false,
            openTime: null,
            closeTime: null,
            breakStartTime: null,
            breakEndTime: null,
          };
          const hasBreak =
            day.breakStartTime !== null || day.breakEndTime !== null;
          const dayError = errors?.[dayOfWeek];
          const openId = `${idPrefix}-open-${dayOfWeek}`;
          const closeId = `${idPrefix}-close-${dayOfWeek}`;
          const breakToggleId = `${idPrefix}-break-toggle-${dayOfWeek}`;
          const breakStartId = `${idPrefix}-break-start-${dayOfWeek}`;
          const breakEndId = `${idPrefix}-break-end-${dayOfWeek}`;

          return (
            <div
              key={dayOfWeek}
              className={`${styles.dayRow} ${
                dayError ? styles.dayRowError : ''
              } ${!day.isOpen ? styles.dayRowClosed : ''}`}
            >
              <div className={styles.dayTop}>
                <div className={styles.dayIdentity}>
                  <span className={styles.dayName}>
                    {compact ? shortLabel : label}
                  </span>
                  {compact ? (
                    <span className={styles.dayFullHint}>{label}</span>
                  ) : null}
                </div>

                <button
                  aria-pressed={day.isOpen}
                  className={`${styles.statusToggle} ${
                    day.isOpen ? styles.statusToggleOpen : ''
                  }`}
                  disabled={disabled}
                  onClick={() => handleToggleOpen(day)}
                  type="button"
                >
                  <span className={styles.statusDot} aria-hidden="true" />
                  <span>{day.isOpen ? 'Aberto' : 'Fechado'}</span>
                </button>
              </div>

              {day.isOpen ? (
                <div className={styles.timesArea}>
                  <div className={styles.timePair}>
                    <div className={styles.timeField}>
                      <label htmlFor={openId}>Abertura</label>
                      <input
                        id={openId}
                        type="time"
                        disabled={disabled}
                        value={day.openTime ?? ''}
                        onChange={(event) =>
                          updateDay(dayOfWeek, (current) => ({
                            ...current,
                            openTime: event.target.value || null,
                          }))
                        }
                      />
                    </div>

                    <div className={styles.timeField}>
                      <label htmlFor={closeId}>Fechamento</label>
                      <input
                        id={closeId}
                        type="time"
                        disabled={disabled}
                        value={day.closeTime ?? ''}
                        onChange={(event) =>
                          updateDay(dayOfWeek, (current) => ({
                            ...current,
                            closeTime: event.target.value || null,
                          }))
                        }
                      />
                    </div>
                  </div>

                  <div className={styles.breakArea}>
                    <label
                      className={styles.breakCheckbox}
                      htmlFor={breakToggleId}
                    >
                      <input
                        id={breakToggleId}
                        type="checkbox"
                        checked={hasBreak}
                        disabled={disabled}
                        onChange={(event) =>
                          handleToggleBreak(day, event.target.checked)
                        }
                      />
                      <span>Intervalo (almoço)</span>
                    </label>

                    {hasBreak ? (
                      <div className={styles.timePair}>
                        <div className={styles.timeField}>
                          <label htmlFor={breakStartId}>Início</label>
                          <input
                            id={breakStartId}
                            type="time"
                            disabled={disabled}
                            value={day.breakStartTime ?? ''}
                            onChange={(event) =>
                              updateDay(dayOfWeek, (current) => ({
                                ...current,
                                breakStartTime: event.target.value || null,
                              }))
                            }
                          />
                        </div>

                        <div className={styles.timeField}>
                          <label htmlFor={breakEndId}>Retorno</label>
                          <input
                            id={breakEndId}
                            type="time"
                            disabled={disabled}
                            value={day.breakEndTime ?? ''}
                            onChange={(event) =>
                              updateDay(dayOfWeek, (current) => ({
                                ...current,
                                breakEndTime: event.target.value || null,
                              }))
                            }
                          />
                        </div>
                      </div>
                    ) : null}
                  </div>
                </div>
              ) : (
                <p className={styles.closedNote}>Sem atendimento neste dia</p>
              )}

              {dayError ? (
                <p className={styles.dayErrorText} role="alert">
                  {dayError}
                </p>
              ) : null}
            </div>
          );
        })}
      </div>
    </div>
  );
}
