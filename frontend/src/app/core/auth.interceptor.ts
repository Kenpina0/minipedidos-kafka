import { HttpInterceptorFn } from '@angular/common/http';

/**
 * Interceptor funcional que adjunta el JWT a todas las llamadas al backend.
 * Es el equivalente en el cliente al filtro JwtAuthFilter del servidor.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const token = localStorage.getItem('minipedidos.jwt');
  if (!token) return next(req);

  const clonada = req.clone({
    setHeaders: { Authorization: `Bearer ${token}` }
  });
  return next(clonada);
};
