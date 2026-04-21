import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { By } from '@angular/platform-browser';
import { RevisionCompareComponent } from './revision-compare.component';
import { RevisionsService } from '../../services/revisions.service';
import { DrawingService } from '../../services/drawing.service';

describe('RevisionCompareComponent', () => {
  let fixture: ComponentFixture<RevisionCompareComponent>;
  let component: RevisionCompareComponent;
  let httpMock: HttpTestingController;

  function boot(drawingId: string | null, left: string | null, right: string | null) {
    TestBed.configureTestingModule({
      imports: [HttpClientTestingModule, CommonModule, FormsModule],
      declarations: [RevisionCompareComponent],
      providers: [
        RevisionsService,
        DrawingService,
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              paramMap: convertToParamMap(drawingId ? { drawingId } : {}),
              queryParamMap: convertToParamMap({
                ...(left ? { left } : {}),
                ...(right ? { right } : {})
              })
            }
          }
        }
      ]
    });
    fixture = TestBed.createComponent(RevisionCompareComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
  }

  afterEach(() => httpMock.verify());

  it('renders both panels with full SVG drawings when the API returns two revisions', fakeAsync(() => {
    boot('d-1', 'r-1', 'r-2');
    fixture.detectChanges();
    const req = httpMock.expectOne(
      r => r.url === '/api/drawings/d-1/revisions/compare'
        && r.params.get('left')  === 'r-1'
        && r.params.get('right') === 'r-2');
    req.flush({
      drawingId: 'd-1',
      left:  { id: 'r-1', drawingId: 'd-1', revisionNumber: 1, fileSha256: 'aaa',
               uploadedAt: 'now', status: 'ACTIVE',
               fileUrl: '/api/drawings/d-1/revisions/r-1/file', thumbnailUrl: '/thumb' },
      right: { id: 'r-2', drawingId: 'd-1', revisionNumber: 2, fileSha256: 'bbb',
               uploadedAt: 'now', status: 'PINNED',
               fileUrl: '/api/drawings/d-1/revisions/r-2/file', thumbnailUrl: '/thumb' }
    });
    tick(); fixture.detectChanges();

    // Drawings render via <img [src]=fileUrl> — the browser never executes
    // scripts in SVGs loaded this way, so compare no longer bypasses the
    // Angular sanitizer and no secondary HTTP fetch for SVG text is issued.
    expect(fixture.debugElement.query(By.css('[data-testid="compare-left"]'))).not.toBeNull();
    expect(fixture.debugElement.query(By.css('[data-testid="compare-right"]'))).not.toBeNull();
    const leftImg = fixture.debugElement.query(By.css('[data-testid="compare-left-svg"]'))
      ?.nativeElement as HTMLImageElement | undefined;
    const rightImg = fixture.debugElement.query(By.css('[data-testid="compare-right-svg"]'))
      ?.nativeElement as HTMLImageElement | undefined;
    expect(leftImg?.getAttribute('src')).toBe('/api/drawings/d-1/revisions/r-1/file');
    expect(rightImg?.getAttribute('src')).toBe('/api/drawings/d-1/revisions/r-2/file');

    const leftStatus = fixture.debugElement.query(By.css('[data-testid="left-status"]'))
      .nativeElement as HTMLElement;
    const rightStatus = fixture.debugElement.query(By.css('[data-testid="right-status"]'))
      .nativeElement as HTMLElement;
    expect(leftStatus.textContent).toContain('ACTIVE');
    expect(rightStatus.textContent).toContain('PINNED');
  }));

  it('shows error state when the backend returns 404', fakeAsync(() => {
    boot('d-1', 'r-1', 'r-missing');
    fixture.detectChanges();
    httpMock.expectOne(r => r.url === '/api/drawings/d-1/revisions/compare')
      .flush({ error: 'not_found', message: 'Revision not found' },
             { status: 404, statusText: 'Not Found' });
    tick(); fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('[data-testid="compare-error"]'))).not.toBeNull();
  }));

  it('short-circuits to error state when a required param is missing', () => {
    boot('d-1', null, null);
    fixture.detectChanges();
    expect(component.state).toBe('error');
    expect(fixture.debugElement.query(By.css('[data-testid="compare-error"]'))).not.toBeNull();
  });
});
