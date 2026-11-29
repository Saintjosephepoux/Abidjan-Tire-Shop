// Small helper for the HTML frontend. This file is served by Spring Boot at /js/shop-api.js.
// Example: const products = await ShopApi.getProducts();
window.ShopApi = {
  async request(path, options = {}) {
    const response = await fetch(`/api${path}`, {
      headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
      ...options
    });
    const body = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(body.message || `Request failed (${response.status})`);
    return body;
  },
  getDashboard() { return this.request('/dashboard'); },
  getProducts() { return this.request('/products'); },
  addProduct(product) { return this.request('/products', { method: 'POST', body: JSON.stringify(product) }); },
  getCustomers() { return this.request('/customers'); },
  addCustomer(customer) { return this.request('/customers', { method: 'POST', body: JSON.stringify(customer) }); },
  getSales() { return this.request('/sales'); },
  createSale(sale) { return this.request('/sales', { method: 'POST', body: JSON.stringify(sale) }); }
};
