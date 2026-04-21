import { TestBed } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { DrawingService, Layer, MeasureResponse, ViewerState } from './drawing.service';

describe('DrawingService', () => {
  let service: DrawingService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [HttpClientTestingModule], providers: [DrawingService] });
    service = TestBed.inject(DrawingService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('getViewerState hits the drawing-scoped path', () => {
    const drawing = 'd1';
    const payload: ViewerState = {
      drawingId: drawing, zoomPercent: 100, panX: 0, panY: 0, rotationDegrees: 0,
      hiddenLayers: [], snapEnabled: false, updatedAt: 'now'
    };
    service.getViewerState(drawing).subscribe(s => expect(s).toEqual(payload));
    const req = httpMock.expectOne(`/api/drawings/${drawing}/viewer-state`);
    expect(req.request.method).toBe('GET');
    req.flush(payload);
  });

  it('putViewerState sends the patch body', () => {
    service.putViewerState('d1', { zoomPercent: 150 }).subscribe();
    const req = httpMock.expectOne('/api/drawings/d1/viewer-state');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ zoomPercent: 150 });
    req.flush({
      drawingId: 'd1', zoomPercent: 150, panX: 0, panY: 0, rotationDegrees: 0,
      hiddenLayers: [], snapEnabled: false, updatedAt: 'now'
    });
  });

  it('listLayers pulls the revision-scoped list', () => {
    const layers: Layer[] = [{ id: '1', name: 'WALLS', colorRgb: 0xff0000, defaultVisible: true }];
    service.listLayers('d1', 'r1').subscribe(l => expect(l).toEqual(layers));
    const req = httpMock.expectOne('/api/drawings/d1/revisions/r1/layers');
    expect(req.request.method).toBe('GET');
    req.flush(layers);
  });

  it('measure posts pointA/pointB under the revision path', () => {
    const expected: MeasureResponse = { distanceText: '5.00 mm', unit: 'mm', rawDistance: '5' };
    service.measure('d1', 'r1', { x: 0, y: 0 }, { x: 3, y: 4 })
      .subscribe(m => expect(m).toEqual(expected));
    const req = httpMock.expectOne('/api/drawings/d1/revisions/r1/measure');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ pointA: { x: 0, y: 0 }, pointB: { x: 3, y: 4 } });
    req.flush(expected);
  });

  it('fileUrl returns the revision file path', () => {
    expect(service.fileUrl('d1', 'r1')).toBe('/api/drawings/d1/revisions/r1/file');
  });
});
