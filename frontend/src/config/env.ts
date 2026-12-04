export function resolveApiBaseUrl(rawApiBaseUrl: unknown): string {
  if (typeof rawApiBaseUrl !== 'string') {
    return 'http://localhost:8080';
  }
  const trimmed = rawApiBaseUrl.trim();
  if (trimmed === '' || trimmed === '/') {
    return '';
  }
  return trimmed.replace(/\/+$/, '');
}

export const appConfig = {
  apiBaseUrl: resolveApiBaseUrl(import.meta.env.VITE_API_BASE_URL),
} as const;
