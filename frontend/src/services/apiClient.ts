import axios, { type AxiosRequestConfig } from 'axios';
import { appConfig } from '../config/env';
import type { ApiErrorResponse } from '../types/common';

export class ApiClientError extends Error {
  readonly status: number;
  readonly fieldErrors: Record<string, string>;
  readonly isNetworkError: boolean;
  readonly path?: string;

  constructor(
    status: number,
    message: string,
    fieldErrors: Record<string, string> = {},
    isNetworkError = false,
    path?: string
  ) {
    super(message);
    this.name = 'ApiClientError';
    this.status = status;
    this.fieldErrors = fieldErrors;
    this.isNetworkError = isNetworkError;
    this.path = path;
  }
}

export const httpClient = axios.create({
  baseURL: appConfig.apiBaseUrl,
  timeout: 15000,
  headers: {
    Accept: 'application/json',
  },
});

export function isRequestAborted(error: unknown): boolean {
  if (error instanceof DOMException && error.name === 'AbortError') {
    return true;
  }
  if (axios.isCancel(error)) {
    return true;
  }
  return axios.isAxiosError(error) && error.code === 'ERR_CANCELED';
}

export function normalizeApiError(error: unknown): ApiClientError {
  if (error instanceof ApiClientError) {
    return error;
  }

  if (axios.isAxiosError(error)) {
    if (!error.response) {
      return new ApiClientError(
        0,
        'Unable to reach backend API. Check that the backend server is running and CORS is allowed.',
        {},
        true
      );
    }

    const status = error.response.status;
    const data = error.response.data as Partial<ApiErrorResponse> | undefined;
    const message =
      data && typeof data.message === 'string' && data.message.trim().length > 0
        ? data.message
        : `API request failed with HTTP ${status}`;
    const fieldErrors =
      data && data.fieldErrors && typeof data.fieldErrors === 'object'
        ? data.fieldErrors
        : {};

    return new ApiClientError(status, message, fieldErrors, false, data?.path);
  }

  if (error instanceof Error) {
    return new ApiClientError(0, error.message);
  }

  return new ApiClientError(0, 'An unexpected client error occurred');
}

function normalizePath(path: string): string {
  return path.startsWith('/') ? path : `/${path}`;
}

export async function apiGet<T>(
  path: string,
  config?: AxiosRequestConfig
): Promise<T> {
  try {
    const response = await httpClient.get<T>(normalizePath(path), config);
    return response.data;
  } catch (error) {
    if (isRequestAborted(error)) {
      throw error;
    }
    throw normalizeApiError(error);
  }
}

export async function apiPost<TResponse, TRequest = unknown>(
  path: string,
  body: TRequest,
  config?: AxiosRequestConfig
): Promise<TResponse> {
  try {
    const response = await httpClient.post<TResponse>(normalizePath(path), body, {
      ...config,
      headers: {
        'Content-Type': 'application/json',
        ...config?.headers,
      },
    });
    return response.data;
  } catch (error) {
    if (isRequestAborted(error)) {
      throw error;
    }
    throw normalizeApiError(error);
  }
}

export async function apiPut<TResponse, TRequest = unknown>(
  path: string,
  body: TRequest,
  config?: AxiosRequestConfig
): Promise<TResponse> {
  try {
    const response = await httpClient.put<TResponse>(normalizePath(path), body, {
      ...config,
      headers: {
        'Content-Type': 'application/json',
        ...config?.headers,
      },
    });
    return response.data;
  } catch (error) {
    if (isRequestAborted(error)) {
      throw error;
    }
    throw normalizeApiError(error);
  }
}

export async function apiPostMultipart<TResponse>(
  path: string,
  formData: FormData,
  config?: AxiosRequestConfig
): Promise<TResponse> {
  try {
    const response = await httpClient.post<TResponse>(
      normalizePath(path),
      formData,
      config
    );
    return response.data;
  } catch (error) {
    if (isRequestAborted(error)) {
      throw error;
    }
    throw normalizeApiError(error);
  }
}
