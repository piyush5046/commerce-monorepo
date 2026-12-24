import { Injectable } from '@angular/core';

const CHECKOUT_CLAIM_PREFIX = 'commerce_gift_checkout_v1_';
const STAGED_CLAIM_PREFIX = 'commerce_gift_staged_v1_';

export interface StagedGiftClaim {
  token: string;
  quantity: number;
}

@Injectable({ providedIn: 'root' })
export class GiftRegistryCheckoutService {
  stageClaim(productId: number, claim: StagedGiftClaim): void {
    sessionStorage.setItem(
      this.stagedClaimKey(productId, claim.token),
      String(claim.quantity),
    );
  }

  stagedClaims(productId: number): StagedGiftClaim[] {
    const prefix = `${STAGED_CLAIM_PREFIX}${productId}_`;
    const claims: StagedGiftClaim[] = [];
    for (let index = 0; index < sessionStorage.length; index += 1) {
      const key = sessionStorage.key(index);
      if (!key?.startsWith(prefix)) continue;
      const quantity = Number(sessionStorage.getItem(key));
      const token = key.slice(prefix.length);
      if (token && Number.isSafeInteger(quantity) && quantity > 0) {
        claims.push({ token, quantity });
      }
    }
    return claims;
  }

  clearStagedClaims(productId: number, claims: StagedGiftClaim[]): void {
    for (const claim of claims) {
      sessionStorage.removeItem(this.stagedClaimKey(productId, claim.token));
    }
  }

  queueClaim(token: string, cartProductId: number, quantity: number): void {
    sessionStorage.setItem(
      `${CHECKOUT_CLAIM_PREFIX}${token}`,
      `${cartProductId}:${quantity}`,
    );
  }

  tokensForCart(items: Array<{ productId: number; quantity: number }>): string[] {
    const remainingByProduct = new Map(items.map((item) => [item.productId, item.quantity]));
    const claims: string[] = [];
    for (let index = 0; index < sessionStorage.length; index += 1) {
      const key = sessionStorage.key(index);
      if (!key?.startsWith(CHECKOUT_CLAIM_PREFIX)) continue;
      const [productIdText, quantityText] = (sessionStorage.getItem(key) ?? '').split(':');
      const productId = Number(productIdText);
      const quantity = Number(quantityText);
      const remaining = remainingByProduct.get(productId);
      if (
        !Number.isSafeInteger(productId) ||
        !Number.isSafeInteger(quantity) ||
        quantity < 1 ||
        remaining === undefined ||
        quantity > remaining
      ) {
        continue;
      }
      claims.push(key.slice(CHECKOUT_CLAIM_PREFIX.length));
      remainingByProduct.set(productId, remaining - quantity);
    }
    return claims;
  }

  clearClaims(tokens: string[]): void {
    for (const token of tokens) {
      sessionStorage.removeItem(`${CHECKOUT_CLAIM_PREFIX}${token}`);
    }
  }

  removeClaim(token: string): void {
    sessionStorage.removeItem(`${CHECKOUT_CLAIM_PREFIX}${token}`);
  }

  private stagedClaimKey(productId: number, token: string): string {
    return `${STAGED_CLAIM_PREFIX}${productId}_${token}`;
  }
}
