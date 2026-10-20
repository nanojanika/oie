export interface SweepLogger {
  info(message: string): void;
  warn(message: string, error?: unknown): void;
}
