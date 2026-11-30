import { useCallback, useEffect, useState } from 'react';
import { api, errorMessage } from './api';

export interface ApiResult<T> {
  data: T | null;
  error: string | null;
  loading: boolean;
  refresh: () => void;
  setData: (data: T | null) => void;
}

export function useApi<T>(path: string | null): ApiResult<T> {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [version, setVersion] = useState(0);

  const refresh = useCallback(() => {
    setVersion((current) => current + 1);
  }, []);

  useEffect(() => {
    let active = true;
    setData(null);
    setError(null);
    if (!path) {
      setLoading(false);
      return () => {
        active = false;
      };
    }

    setLoading(true);
    api
      .get<T>(path)
      .then((result) => {
        if (active) {
          setData(result);
        }
      })
      .catch((caught: unknown) => {
        if (active) {
          setData(null);
          setError(errorMessage(caught));
        }
      })
      .finally(() => {
        if (active) {
          setLoading(false);
        }
      });

    return () => {
      active = false;
    };
  }, [path, version]);

  return { data, error, loading, refresh, setData };
}
