import { TestBed } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { MarkupsService, Markup } from './markups.service';

describe('MarkupsService', () => {
  let service: MarkupsService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [HttpClientTestingModule], providers: [MarkupsService] });
    service = TestBed.inject(MarkupsService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  const pin: Markup = {
    id: 'm-1', drawingRevisionId: 'r-1', type: 'PIN', color: 'RED',
    geometry: { x: 10, y: 20 }, createdAt: 'now', updatedAt: 'now'
  };

  it('list hits /api/revisions/:rev/markups', (done) => {
    service.list('r-1').subscribe(out => {
      expect(out).toEqual([pin]);
      done();
    });
    const req = httpMock.expectOne('/api/revisions/r-1/markups');
    expect(req.request.method).toBe('GET');
    req.flush([pin]);
  });

  it('create posts payload with the CSRF header', (done) => {
    service.create('r-1', {
      type: 'PIN', color: 'RED', geometry: { x: 3, y: 4 }, noteText: 'hi'
    }, 'csrf-abc').subscribe(() => done());
    const req = httpMock.expectOne('/api/revisions/r-1/markups');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({
      type: 'PIN', color: 'RED', geometry: { x: 3, y: 4 }, noteText: 'hi'
    });
    expect(req.request.headers.get('X-XSRF-TOKEN')).toBe('csrf-abc');
    req.flush(pin);
  });

  it('remove DELETEs with the CSRF header', (done) => {
    service.remove('r-1', 'm-1', 'csrf-xyz').subscribe(() => done());
    const req = httpMock.expectOne('/api/revisions/r-1/markups/m-1');
    expect(req.request.method).toBe('DELETE');
    expect(req.request.headers.get('X-XSRF-TOKEN')).toBe('csrf-xyz');
    req.flush(null);
  });

  it('surfaces 400 validation errors to subscribers', (done) => {
    service.create('r-1', { type: 'PIN', color: 'BLUE', geometry: { x: 0, y: 0 } }, 'c')
      .subscribe({
        next: () => fail(),
        error: err => {
          expect(err.status).toBe(400);
          expect(err.error.error).toBe('validation_failed');
          done();
        }
      });
    httpMock.expectOne('/api/revisions/r-1/markups').flush(
      { error: 'validation_failed', message: 'pin must be RED' },
      { status: 400, statusText: 'Bad Request' });
  });
});
