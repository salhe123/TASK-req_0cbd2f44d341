import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { RouterTestingModule } from '@angular/router/testing';
import { CommonModule } from '@angular/common';
import { By } from '@angular/platform-browser';
import { DrawingViewerComponent } from './drawing-viewer.component';
import { CanvasViewerComponent } from '../../canvas/canvas-viewer.component';
import { MarkupsService } from '../../services/markups.service';
import { RevisionsService } from '../../services/revisions.service';
import { DrawingService } from '../../services/drawing.service';

const STUB_REVISION = {
  id: 'r-1', drawingId: 'd-1', revisionNumber: 1, fileSha256: 'x',
  uploadedAt: 'now', status: 'ACTIVE', fileUrl: '/file', thumbnailUrl: '/thumb'
};

describe('DrawingViewerComponent', () => {
  let fixture: ComponentFixture<DrawingViewerComponent>;
  let component: DrawingViewerComponent;
  let httpMock: HttpTestingController;

  function boot(drawingId: string = 'd-1') {
    TestBed.configureTestingModule({
      imports: [HttpClientTestingModule, FormsModule, CommonModule, RouterTestingModule],
      declarations: [DrawingViewerComponent, CanvasViewerComponent],
      providers: [
        MarkupsService, RevisionsService, DrawingService,
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ drawingId }) } }
        }
      ]
    });
    fixture = TestBed.createComponent(DrawingViewerComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
  }

  function flushSelectRevision(revisionId = 'r-1', drawingId = 'd-1'): void {
    httpMock.expectOne(`/api/revisions/${revisionId}/markups`).flush([]);
    httpMock.expectOne(`/api/drawings/${drawingId}/revisions/${revisionId}/layers`).flush([]);
    httpMock.expectOne(`/api/drawings/${drawingId}/viewer-state`).flush({
      drawingId, zoomPercent: 100, panX: 0, panY: 0,
      rotationDegrees: 0, hiddenLayers: [], snapEnabled: false, updatedAt: 'now'
    });
    httpMock.expectOne(`/api/drawings/${drawingId}/revisions/${revisionId}/file`)
      .flush('<svg></svg>');
  }

  afterEach(() => httpMock.verify());

  it('loads revisions, selects the first, and lists its markups', fakeAsync(() => {
    boot();
    fixture.detectChanges();

    httpMock.expectOne('/api/drawings/d-1/revisions').flush([
      { ...STUB_REVISION, id: 'r-1' }
    ]);
    tick(); fixture.detectChanges();

    httpMock.expectOne('/api/revisions/r-1/markups').flush([
      { id: 'm-1', drawingRevisionId: 'r-1', type: 'PIN', color: 'RED',
        geometry: { x: 10, y: 20 }, createdAt: 'now', updatedAt: 'now' }
    ]);
    httpMock.expectOne('/api/drawings/d-1/revisions/r-1/layers').flush([]);
    httpMock.expectOne('/api/drawings/d-1/viewer-state').flush({
      drawingId: 'd-1', zoomPercent: 100, panX: 0, panY: 0,
      rotationDegrees: 0, hiddenLayers: [], snapEnabled: false, updatedAt: 'now'
    });
    httpMock.expectOne('/api/drawings/d-1/revisions/r-1/file').flush('<svg></svg>');
    tick(); fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('[data-testid="viewer-revision"]'))).not.toBeNull();
    const items = fixture.debugElement.queryAll(By.css('[data-testid="markup-list"] > li'));
    expect(items.length).toBe(1);
    expect(items[0].nativeElement.getAttribute('data-markup-id')).toBe('m-1');
  }));

  it('renders empty-state copy when a revision has no markups', fakeAsync(() => {
    boot();
    fixture.detectChanges();
    httpMock.expectOne('/api/drawings/d-1/revisions').flush([{ ...STUB_REVISION }]);
    tick(); fixture.detectChanges();
    flushSelectRevision();
    tick(); fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('[data-testid="markup-empty"]'))).not.toBeNull();
  }));

  it('surfaces error state when /api/drawings/.../revisions fails', fakeAsync(() => {
    boot();
    fixture.detectChanges();
    httpMock.expectOne('/api/drawings/d-1/revisions')
      .flush('boom', { status: 500, statusText: 'Server Error' });
    tick(); fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('[data-testid="viewer-error"]'))).not.toBeNull();
  }));

  it('addPin POSTs with the CSRF header from document.cookie and appends the pin', fakeAsync(() => {
    Object.defineProperty(document, 'cookie', {
      configurable: true, writable: true,
      value: 'XSRF-TOKEN=csrf-token-xyz; VIEWER_SESSION=abc'
    });
    boot();
    fixture.detectChanges();
    httpMock.expectOne('/api/drawings/d-1/revisions').flush([{ ...STUB_REVISION }]);
    tick(); fixture.detectChanges();
    flushSelectRevision();
    tick(); fixture.detectChanges();

    component.newX = 42;
    component.newY = 99;
    component.newNote = 'hello';
    fixture.detectChanges();
    component.addPin(new Event('submit'));

    const req = httpMock.expectOne('/api/revisions/r-1/markups');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({
      type: 'PIN', color: 'RED', geometry: { x: 42, y: 99 }, noteText: 'hello'
    });
    expect(req.request.headers.get('X-XSRF-TOKEN')).toBe('csrf-token-xyz');
    req.flush({
      id: 'm-new', drawingRevisionId: 'r-1', type: 'PIN', color: 'RED',
      geometry: { x: 42, y: 99 }, noteText: 'hello',
      createdAt: 'now', updatedAt: 'now'
    });
    tick(); fixture.detectChanges();

    const items = fixture.debugElement.queryAll(By.css('[data-testid="markup-list"] > li'));
    expect(items.length).toBe(1);
    expect(items[0].nativeElement.getAttribute('data-markup-id')).toBe('m-new');
    expect(component.newX).toBeNull();
    expect(component.newY).toBeNull();
    expect(component.newNote).toBe('');
  }));

  it('addPin surfaces a server error without discarding pending form state', fakeAsync(() => {
    Object.defineProperty(document, 'cookie', {
      configurable: true, writable: true,
      value: 'XSRF-TOKEN=csrf-token-xyz'
    });
    boot();
    fixture.detectChanges();
    httpMock.expectOne('/api/drawings/d-1/revisions').flush([{ ...STUB_REVISION }]);
    tick(); fixture.detectChanges();
    flushSelectRevision();
    tick(); fixture.detectChanges();

    component.newX = 1; component.newY = 2;
    component.addPin(new Event('submit'));
    httpMock.expectOne('/api/revisions/r-1/markups').flush(
      { error: 'validation_failed', message: 'pin must be RED' },
      { status: 400, statusText: 'Bad Request' });
    tick(); fixture.detectChanges();

    const err = fixture.debugElement.query(By.css('[data-testid="markup-error"]'))
      .nativeElement as HTMLElement;
    expect(err.textContent).toContain('pin must be RED');
  }));

  it('removeMarkup DELETEs with the CSRF header and drops the row', fakeAsync(() => {
    Object.defineProperty(document, 'cookie', {
      configurable: true, writable: true,
      value: 'XSRF-TOKEN=csrf-del'
    });
    boot();
    fixture.detectChanges();
    httpMock.expectOne('/api/drawings/d-1/revisions').flush([{ ...STUB_REVISION }]);
    tick(); fixture.detectChanges();

    httpMock.expectOne('/api/revisions/r-1/markups').flush([
      { id: 'm-kill', drawingRevisionId: 'r-1', type: 'PIN', color: 'RED',
        geometry: { x: 0, y: 0 }, createdAt: 'now', updatedAt: 'now' }
    ]);
    httpMock.expectOne('/api/drawings/d-1/revisions/r-1/layers').flush([]);
    httpMock.expectOne('/api/drawings/d-1/viewer-state').flush({
      drawingId: 'd-1', zoomPercent: 100, panX: 0, panY: 0,
      rotationDegrees: 0, hiddenLayers: [], snapEnabled: false, updatedAt: 'now'
    });
    httpMock.expectOne('/api/drawings/d-1/revisions/r-1/file').flush('<svg></svg>');
    tick(); fixture.detectChanges();

    component.removeMarkup(component.markups[0]);
    const delReq = httpMock.expectOne('/api/revisions/r-1/markups/m-kill');
    expect(delReq.request.method).toBe('DELETE');
    expect(delReq.request.headers.get('X-XSRF-TOKEN')).toBe('csrf-del');
    delReq.flush(null);
    tick(); fixture.detectChanges();

    const items = fixture.debugElement.queryAll(By.css('[data-testid="markup-list"] > li'));
    expect(items.length).toBe(0);
  }));

  it('guards against missing drawingId route param', () => {
    boot('');
    fixture.detectChanges();
    expect(component.state).toBe('error');
  });
});
