export interface DatabaseStatus {
  status: 'UP' | 'DOWN' | string;
  product: string;
}

export interface HealthResponse {
  status: 'UP' | 'DEGRADED' | string;
  service: string;
  dataMode: string;
  database: DatabaseStatus;
  timestamp: string;
}
