import { GiftRegistryCheckoutService } from './gift-registry-checkout.service';

describe('GiftRegistryCheckoutService', () => {
  beforeEach(() => sessionStorage.clear());
  afterEach(() => sessionStorage.clear());

  it('only submits queued claims whose units are present in the cart', () => {
    const checkout = new GiftRegistryCheckoutService();
    checkout.queueClaim('claim-one', 7, 2);
    checkout.queueClaim('claim-two', 7, 2);
    checkout.queueClaim('claim-other-product', 8, 1);

    expect(checkout.tokensForCart([{ productId: 7, quantity: 3 }])).toEqual(['claim-one']);
    expect(checkout.tokensForCart([{ productId: 7, quantity: 4 }])).toEqual([
      'claim-one',
      'claim-two',
    ]);

    checkout.clearClaims(['claim-one']);
    expect(checkout.tokensForCart([{ productId: 7, quantity: 4 }])).toEqual(['claim-two']);
  });

  it('stages and clears claims for the selected product family', () => {
    const checkout = new GiftRegistryCheckoutService();
    checkout.stageClaim(12, { token: 'claim-token', quantity: 2 });

    expect(checkout.stagedClaims(12)).toEqual([{ token: 'claim-token', quantity: 2 }]);
    expect(checkout.stagedClaims(13)).toEqual([]);

    checkout.clearStagedClaims(12, [{ token: 'claim-token', quantity: 2 }]);
    expect(checkout.stagedClaims(12)).toEqual([]);
  });
});
