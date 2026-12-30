// src/api/axiosClient.ts
import axios from 'axios';

const axiosClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api',
  headers: {
    'Content-Type': 'application/json',
  },
});

// Interceptor: Tự động gắn Token vào header nếu có
axiosClient.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('accessToken');
    if (token) {
      config.headers['Authorization'] = `Bearer ${token}`;
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

export function endSession(token: string | null) {
  // Phản hồi đến muộn không được xóa phiên vừa đăng nhập.
  if (!token || token !== localStorage.getItem('accessToken')) return;
  localStorage.removeItem('accessToken');
  localStorage.removeItem('user');
  window.location.replace('/login');
}

axiosClient.interceptors.response.use(
  response => response,
  error => {
    if (axios.isAxiosError(error) && error.response?.status === 401
        && error.config && error.config.url !== '/auth/login') {
      const token = localStorage.getItem('accessToken');
      if (error.config.headers.get('Authorization') === `Bearer ${token}`) {
        endSession(token);
      }
    }
    return Promise.reject(error);
  }
);

export default axiosClient;
