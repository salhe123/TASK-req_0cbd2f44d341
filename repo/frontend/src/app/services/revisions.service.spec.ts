import { TestBed } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { RevisionsService, Revision, CompareResult } from './revisions.service';

describe('RevisionsService', () => {
  let service: RevisionsService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [HttpClientTestingModule], providers: [RevisionsService] });
    service = TestBed.inject(RevisionsService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  const rev = (num: number, status: Revision['status']): Revision => ({
    id: 'r-' + num, drawingId: 'd-1', revisionNumber: num,
    fileSha256: 'sha-' + num, uploadedAt: 'now', status,
    fileUrl: `/api/drawings/d-1/revisions/r-${num}/file`,
    thumbnailUrl: `/api/drawings/d-1/revisions/r-${num}/thumbnail`
  });

  it('list hits the drawing-scoped path', (done) => {
    service.list('d-1').subscribe(out => {
      expect(out.length).toBe(2);
      done();
    });
    const req = httpMock.expectOne('/api/drawings/d-1/revisions');
    expect(req.request.method).toBe('GET');
    req.flush([rev(1, 'ACTIVE'), rev(2, 'PINNED')]);
  });

  it('compare sends left/right as query params and returns metadata', (done) => {
    const payload: CompareResult = {
      drawingId: 'd-1', left: rev(1, 'ACTIVE'), right: rev(2, 'PINNED')
    };
    service.compare('d-1', 'r-1', 'r-2').subscribe(out => {
      expect(out.left.revisionNumber).toBe(1);
      expect(out.right.revisionNumber).toBe(2);
      done();
    });
    const req = httpMock.expectOne(
      r => r.url === '/api/drawings/d-1/revisions/compare'
        && r.params.get('left')  === 'r-1'
        && r.params.get('right') === 'r-2');
    expect(req.request.method).toBe('GET');
    req.flush(payload);
  });

  it('list propagates 404 errors to subscribers', (done) => {
    service.list('missing').subscribe({
      next: () => fail(),
      error: err => {
        expect(err.status).toBe(404);
        done();
      }
    });
    httpMock.expectOne('/api/drawings/missing/revisions').flush(
      { error: 'not_found', message: 'Drawing not found' },
      { status: 404, statusText: 'Not Found' });
  });
});
