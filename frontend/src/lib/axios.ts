import axios from 'axios';
import { isSessionCheckUrl, notifyForbiddenResponse } from '@/utils/sessionLifecycle';

const API_BASE_URL = `${import.meta.env.VITE_API_URL || ''}/api/v1`;

// Create axios instance
const axiosInstance = axios.create({
    baseURL: API_BASE_URL,
    headers: {
        'Content-Type': 'application/json',
    },
});

// Request interceptor to add JWT token
axiosInstance.interceptors.request.use(
    (config) => {
        config.withCredentials = true;
        return config;
    },
    (error) => {
        return Promise.reject(error);
    }
);

// Response interceptor for error handling
axiosInstance.interceptors.response.use(
    (response) => {
        return response;
    },
    async (error) => {
        const originalRequest = error.config;
        const status = error.response?.status;
        const url = originalRequest?.url;

        // Handle 401 Unauthorized
        if (status === 401 && !isSessionCheckUrl(url) && !originalRequest?._retry) {
            if (originalRequest) {
                originalRequest._retry = true;
            }

            // Clear auth data and redirect to login
            localStorage.removeItem('athos_token');
            localStorage.removeItem('auth_user');
            window.location.href = '/login';

            return Promise.reject(error);
        }

        if (status === 403 && !isSessionCheckUrl(url)) {
            notifyForbiddenResponse(originalRequest?.method);
        }

        // Handle other errors
        if (error.response) {
            // Server responded with error status
            const apiError = {
                message: error.response.data?.message || 'An error occurred',
                details: error.response.data?.details,
                status: error.response.status,
                timestamp: error.response.data?.timestamp || new Date().toISOString(),
            };
            return Promise.reject(apiError);
        } else if (error.request) {
            // Request was made but no response received
            return Promise.reject({
                message: 'Network error. Please check your connection.',
                status: 0,
                timestamp: new Date().toISOString(),
            });
        } else {
            // Something else happened
            return Promise.reject({
                message: error.message || 'An unexpected error occurred',
                status: 0,
                timestamp: new Date().toISOString(),
            });
        }
    }
);

export default axiosInstance;
