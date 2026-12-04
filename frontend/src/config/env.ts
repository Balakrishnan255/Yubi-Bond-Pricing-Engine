const rawApiBaseUrl = import.meta.env.VITE_API_BASE_URL;

export const appConfig = {
  apiBaseUrl:
    typeof rawApiBaseUrl === 'string' && rawApiBaseUrl.trim().length > 0
      ? rawApiBaseUrl.trim().replace(/\/+$/, '')
      : 'http://localhost:8080',
} as const;
