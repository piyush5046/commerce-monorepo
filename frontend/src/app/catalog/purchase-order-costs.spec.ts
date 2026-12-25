import { estimate, validCosts } from './purchase-order-costs';

describe('purchase order costs', () => {
  it('calculates exact totals even beyond JavaScript safe integer precision', () => {
    expect(estimate([{ unitCost: '9999999999.99', quantity: 2147483647 }]))
      .toBe('21474836469978525163.53');
    expect(estimate([{ unitCost: '0', quantity: 2 }, { unitCost: '1.2', quantity: 3 }])).toBe('3.60');
  });

  it('requires valid costs, currency and complete lines', () => {
    expect(validCosts('', [{ unitCost: '0', quantity: 1 }])).toBe(false);
    expect(validCosts('USD', [{ unitCost: '1.001', quantity: 1 }])).toBe(false);
    expect(validCosts('USD', [{ unitCost: '10000000000', quantity: 1 }])).toBe(false);
    expect(estimate([{ unitCost: '', quantity: 1 }])).toBeNull();
    expect(estimate([{ unitCost: '1', quantity: null }])).toBeNull();
  });
});
